"""
MoneyMind ML Engine
Powered by Scikit-learn, Pandas, and NumPy for:
- End-of-month spending prediction (Linear Regression)
- Spending anomaly detection (Isolation Forest / Statistical IQR)
- Category clustering & spending velocity
- 50/30/20 Financial Health Index calculation
"""

import math
from datetime import datetime, timedelta
from typing import List, Dict, Any, Optional

try:
    import numpy as np
    import pandas as pd
    from sklearn.linear_model import LinearRegression
    from sklearn.ensemble import IsolationForest
    ML_LIBRARIES_AVAILABLE = True
except ImportError:
    ML_LIBRARIES_AVAILABLE = False


class FinancialMLEngine:
    def __init__(self):
        self.ml_ready = ML_LIBRARIES_AVAILABLE

    def predict_month_end_spending(self, transactions: List[Dict[str, Any]], current_day: int = None, days_in_month: int = 30) -> Dict[str, Any]:
        """
        Predict end-of-month total spending using Linear Regression on daily cumulative spend.
        """
        expense_txs = [t for t in transactions if t.get("type", "").lower() == "expense"]
        
        if not expense_txs:
            return {
                "predicted_total": 0.0,
                "current_spent": 0.0,
                "projected_overspend": 0.0,
                "daily_velocity": 0.0,
                "confidence_score": 0.5,
                "status": "No expense data available"
            }

        total_spent = sum(float(t.get("amount", 0)) for t in expense_txs)
        now = datetime.now()
        cur_day = current_day or now.day
        if cur_day <= 0:
            cur_day = 1

        if self.ml_ready and len(expense_txs) >= 3:
            try:
                # Group expenses by day of month
                daily_spend = {}
                for t in expense_txs:
                    date_str = t.get("date", now.strftime("%Y-%m-%d"))
                    try:
                        d = datetime.strptime(date_str[:10], "%Y-%m-%d").day
                    except Exception:
                        d = cur_day
                    daily_spend[d] = daily_spend.get(d, 0.0) + float(t.get("amount", 0))

                days = sorted(daily_spend.keys())
                # Cumulative spend series
                cum_spend = []
                running = 0.0
                for d in range(1, cur_day + 1):
                    running += daily_spend.get(d, 0.0)
                    cum_spend.append(running)

                X = np.array(range(1, cur_day + 1)).reshape(-1, 1)
                y = np.array(cum_spend)

                model = LinearRegression()
                model.fit(X, y)
                
                # Predict day 30
                pred_val = model.predict(np.array([[days_in_month]]))[0]
                pred_total = max(float(pred_val), total_spent)
                
                daily_velocity = total_spent / cur_day
                r2 = model.score(X, y)
                confidence = round(max(0.6, min(0.95, float(r2))), 2)

                return {
                    "predicted_total": round(pred_total, 2),
                    "current_spent": round(total_spent, 2),
                    "daily_velocity": round(daily_velocity, 2),
                    "days_remaining": days_in_month - cur_day,
                    "confidence_score": confidence,
                    "trend": "increasing" if model.coef_[0] > 0 else "stable"
                }
            except Exception as e:
                pass

        # Fallback heuristic calculation if ML libraries aren't yet loaded or dataset is small
        daily_velocity = total_spent / max(1, cur_day)
        projected = total_spent + (daily_velocity * (days_in_month - cur_day))
        return {
            "predicted_total": round(projected, 2),
            "current_spent": round(total_spent, 2),
            "daily_velocity": round(daily_velocity, 2),
            "days_remaining": days_in_month - cur_day,
            "confidence_score": 0.75,
            "trend": "projected"
        }

    def detect_anomalies(self, transactions: List[Dict[str, Any]], currency_symbol: str = "RM") -> List[Dict[str, Any]]:
        """
        Detect unusually high spending transactions using IsolationForest or IQR statistics.
        Requires at least 4 expense transactions so alerts are backed by sufficient history.
        """
        expense_txs = [t for t in transactions if t.get("type", "").lower() == "expense" and float(t.get("amount", 0)) > 0]
        if len(expense_txs) < 4:
            return []

        if self.ml_ready:
            try:
                amounts = np.array([float(t.get("amount", 0)) for t in expense_txs]).reshape(-1, 1)
                if float(np.std(amounts)) == 0.0:
                    return []
                # Fit IsolationForest
                iso = IsolationForest(contamination=0.15, random_state=42)
                preds = iso.fit_predict(amounts)
                
                avg_amount = float(np.mean(amounts))
                q75, q25 = np.percentile(amounts, [75, 25])
                iqr = q75 - q25
                upper_bound = q75 + (1.5 * iqr)

                detected = []
                for idx, pred in enumerate(preds):
                    amt = float(expense_txs[idx].get("amount", 0))
                    # Flag if isolation forest marked as -1 AND exceeds upper quartile/avg
                    if pred == -1 and amt > max(avg_amount * 1.5, upper_bound):
                        detected.append({
                            "id": expense_txs[idx].get("id"),
                            "title": expense_txs[idx].get("title", "Transaction"),
                            "amount": amt,
                            "category": expense_txs[idx].get("category", "General"),
                            "date": expense_txs[idx].get("date"),
                            "severity": "HIGH" if amt > avg_amount * 3 else "MEDIUM",
                            "reason": f"ML detected anomaly: {currency_symbol}{amt:,.2f} is significantly above your normal spending cluster (avg {currency_symbol}{avg_amount:,.2f})."
                        })
                return detected
            except Exception:
                pass

        # IQR Fallback
        amounts = sorted([float(t.get("amount", 0)) for t in expense_txs])
        mid = len(amounts) // 2
        q1 = amounts[mid // 2]
        q3 = amounts[mid + (mid // 2)]
        iqr = q3 - q1
        if iqr <= 0:
            return []
        cutoff = q3 + 1.5 * iqr
        
        results = []
        for t in expense_txs:
            amt = float(t.get("amount", 0))
            if amt > cutoff:
                results.append({
                    "id": t.get("id"),
                    "title": t.get("title", "Transaction"),
                    "amount": amt,
                    "category": t.get("category", "General"),
                    "date": t.get("date"),
                    "severity": "HIGH" if amt > cutoff * 1.5 else "MEDIUM",
                    "reason": f"Statistical outlier: {currency_symbol}{amt:,.2f} exceeds 1.5x IQR threshold ({currency_symbol}{cutoff:,.2f})."
                })
        return results

    def calculate_financial_health_score(
        self,
        income: float,
        expenses: float,
        budgets: List[Dict[str, Any]],
        actual_monthly_savings: float = 0.0,
        monthly_income: Optional[float] = None,
        has_savings_records: bool = False,
    ) -> Dict[str, Any]:
        """
        Calculates a 0-100 financial health score based on:
        - Savings Behaviour (Actual Monthly Savings / Monthly Income, 40% weight when available)
        - Budget Control (within limits, 35% weight)
        - Expense-to-Income Ratio (25% weight)
        If no actual savings records exist, Savings Behaviour is marked Unavailable
        rather than assuming remaining balance was saved.
        """
        eff_monthly_income = float(income if monthly_income is None else monthly_income)
        has_actual_savings = bool(has_savings_records)

        if has_actual_savings and eff_monthly_income > 0:
            savings_rate_pct = (float(actual_monthly_savings) / eff_monthly_income) * 100.0
            if savings_rate_pct >= 20.0:
                savings_behaviour_score: Optional[int] = 100
            elif savings_rate_pct >= 15.0:
                savings_behaviour_score = 90
            elif savings_rate_pct >= 10.0:
                savings_behaviour_score = 75
            elif savings_rate_pct >= 5.0:
                savings_behaviour_score = 50
            elif savings_rate_pct >= 1.0:
                savings_behaviour_score = 25
            else:
                savings_behaviour_score = 0
            savings_behaviour_status = "Available"
        else:
            savings_rate_pct = 0.0
            savings_behaviour_score = None
            savings_behaviour_status = "Unavailable"

        # Brand new account with no activity at all
        if income <= 0 and expenses <= 0 and not has_actual_savings:
            return {
                "score": 100,
                "rating": "New Account",
                "savings_rate_pct": 0.0,
                "savings_behaviour_score": None,
                "savings_behaviour_status": "Unavailable",
                "breakdown": {
                    "savings_discipline": 0,
                    "budget_control": 35,
                    "expense_ratio": 25,
                },
            }

        # Budget Control (0-100 scale, 35% weight)
        total_budget_limit = sum(float(b.get("limit", 0)) for b in budgets)
        if total_budget_limit > 0:
            adherence = max(0.0, 1.0 - max(0.0, (expenses - total_budget_limit) / total_budget_limit))
            budget_100 = round(adherence * 100.0)
        else:
            budget_100 = 70

        # Expense-to-Income Ratio (0-100 scale, 25% weight)
        if income <= 0:
            ratio_100 = 100 if expenses <= 0 else 16
        else:
            expense_ratio = expenses / income
            if expense_ratio <= 0.60:
                ratio_100 = 100
            elif expense_ratio <= 0.80:
                ratio_100 = 80
            elif expense_ratio <= 1.0:
                ratio_100 = 48
            else:
                ratio_100 = 16

        budget_weighted = round((budget_100 / 100.0) * 35.0)
        ratio_weighted = round((ratio_100 / 100.0) * 25.0)

        if savings_behaviour_score is not None:
            savings_weighted = round((savings_behaviour_score / 100.0) * 40.0)
            total_score = min(100, max(0, savings_weighted + budget_weighted + ratio_weighted))
        else:
            savings_weighted = 0
            # Re-normalize across the two available components (35 + 25 = 60)
            total_score = min(100, max(0, round(((budget_100 * 0.35) + (ratio_100 * 0.25)) / 0.60)))

        if total_score >= 85:
            rating = "Excellent"
        elif total_score >= 70:
            rating = "Good"
        elif total_score >= 55:
            rating = "Fair"
        else:
            rating = "Needs Attention"

        return {
            "score": total_score,
            "rating": rating,
            "savings_rate_pct": round(savings_rate_pct, 1),
            "savings_behaviour_score": savings_behaviour_score,
            "savings_behaviour_status": savings_behaviour_status,
            "breakdown": {
                "savings_discipline": savings_weighted,
                "budget_control": budget_weighted,
                "expense_ratio": ratio_weighted,
            },
        }


ml_engine = FinancialMLEngine()
