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

    def detect_anomalies(self, transactions: List[Dict[str, Any]]) -> List[Dict[str, Any]]:
        """
        Detect unusually high spending transactions using IsolationForest or IQR statistics.
        """
        expense_txs = [t for t in transactions if t.get("type", "").lower() == "expense"]
        if len(expense_txs) < 4:
            # Fallback simple threshold for tiny sample
            amounts = [float(t.get("amount", 0)) for t in expense_txs]
            avg = sum(amounts) / max(1, len(amounts))
            anomalies = []
            for t in expense_txs:
                amt = float(t.get("amount", 0))
                if amt > avg * 2.2 and amt > 100:
                    anomalies.append({
                        "id": t.get("id"),
                        "title": t.get("title", "Transaction"),
                        "amount": amt,
                        "category": t.get("category", "General"),
                        "date": t.get("date"),
                        "severity": "HIGH" if amt > avg * 3.5 else "MEDIUM",
                        "reason": f"Unusually high spending: {round(amt / max(1, avg), 1)}x higher than average transaction"
                    })
            return anomalies

        if self.ml_ready:
            try:
                amounts = np.array([float(t.get("amount", 0)) for t in expense_txs]).reshape(-1, 1)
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
                    if pred == -1 and amt > max(avg_amount, upper_bound * 0.9):
                        detected.append({
                            "id": expense_txs[idx].get("id"),
                            "title": expense_txs[idx].get("title", "Transaction"),
                            "amount": amt,
                            "category": expense_txs[idx].get("category", "General"),
                            "date": expense_txs[idx].get("date"),
                            "severity": "HIGH" if amt > avg_amount * 3 else "MEDIUM",
                            "reason": f"ML detected anomaly: Transaction of ${amt:.2f} is significantly above normal cluster"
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
                    "reason": f"Statistical outlier: Exceeds 1.5x Interquartile Range (${cutoff:.2f})"
                })
        return results

    def calculate_financial_health_score(self, income: float, expenses: float, budgets: List[Dict[str, Any]]) -> Dict[str, Any]:
        """
        Calculates a 0-100 financial health score based on:
        - Savings Rate (Target 20%+) -> 40 points
        - Budget Adherence (within limits) -> 35 points
        - Expense to Income Ratio (Needs vs Wants) -> 25 points
        """
        if income <= 0:
            return {"score": 50, "rating": "Fair", "breakdown": {"savings": 10, "budget": 20, "ratio": 20}}

        net_savings = income - expenses
        savings_rate = (net_savings / income) if income > 0 else 0

        # Score savings (up to 40 pts)
        if savings_rate >= 0.30:
            savings_score = 40
        elif savings_rate >= 0.20:
            savings_score = 35
        elif savings_rate >= 0.10:
            savings_score = 25
        elif savings_rate > 0:
            savings_score = 15
        else:
            savings_score = 5

        # Score budgets (up to 35 pts)
        total_budget_limit = sum(float(b.get("limit", 0)) for b in budgets)
        if total_budget_limit > 0:
            adherence = max(0, 1.0 - max(0, (expenses - total_budget_limit) / total_budget_limit))
            budget_score = round(adherence * 35)
        else:
            budget_score = 25

        # Score ratio (up to 25 pts)
        expense_ratio = expenses / income
        if expense_ratio <= 0.60:
            ratio_score = 25
        elif expense_ratio <= 0.80:
            ratio_score = 20
        elif expense_ratio <= 1.0:
            ratio_score = 12
        else:
            ratio_score = 4

        total_score = min(100, max(0, savings_score + budget_score + ratio_score))
        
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
            "savings_rate_pct": round(savings_rate * 100, 1),
            "breakdown": {
                "savings_discipline": savings_score,
                "budget_control": budget_score,
                "expense_ratio": ratio_score
            }
        }


ml_engine = FinancialMLEngine()
