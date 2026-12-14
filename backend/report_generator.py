"""
MoneyMind Financial Report Generator
Generates comprehensive executive financial statements, category breakdowns,
cash flow dynamics, and AI insights for users.
"""

from datetime import datetime
from typing import List, Dict, Any, Optional


class FinancialReportGenerator:
    def generate_report(self, user_name: str, income: float, expenses: float,
                        transactions: List[Dict[str, Any]], budgets: List[Dict[str, Any]],
                        health_score: Dict[str, Any], forecast: Dict[str, Any],
                        savings_summary: Optional[Dict[str, Any]] = None) -> Dict[str, Any]:
        now = datetime.now()
        report_id = f"MM-REP-{now.strftime('%Y%m')}-{int(now.timestamp()) % 10000}"
        remaining_balance = income - expenses
        s_info = savings_summary or {}
        has_savings = bool(s_info.get("has_savings_records", False))
        actual_monthly_savings = float(s_info.get("actual_monthly_savings", 0.0))
        total_accumulated_savings = float(s_info.get("total_accumulated_savings", 0.0))
        monthly_savings_goal = float(s_info.get("monthly_savings_goal", 0.0))
        goal_progress_pct = float(s_info.get("goal_progress_pct", 0.0))
        savings_rate = float(health_score.get("savings_rate_pct", 0.0)) if has_savings else 0.0

        # Category Breakdown
        category_totals = {}
        for t in transactions:
            if t.get("type", "").lower() == "expense":
                cat = t.get("category", "General")
                category_totals[cat] = category_totals.get(cat, 0.0) + float(t.get("amount", 0))

        sorted_categories = sorted(category_totals.items(), key=lambda x: x[1], reverse=True)
        top_categories = [
            {
                "category": k,
                "amount": round(v, 2),
                "percentage": round((v / expenses * 100), 1) if expenses > 0 else 0
            }
            for k, v in sorted_categories[:5]
        ]

        # Budget Adherence status
        budget_adherence = []
        for b in budgets:
            cat = b.get("category")
            limit = float(b.get("limit", 0))
            spent = float(b.get("spent", 0))
            variance = limit - spent
            status = "Within Budget" if variance >= 0 else f"Over by ${abs(variance):.2f}"
            budget_adherence.append({
                "category": cat,
                "budgeted": limit,
                "spent": spent,
                "variance": round(variance, 2),
                "status": status
            })

        return {
            "report_id": report_id,
            "generated_at": now.strftime("%B %d, %Y %I:%M %p"),
            "period": now.strftime("%B %Y"),
            "user_name": user_name,
            "executive_summary": {
                "total_income": round(income, 2),
                "total_expenses": round(expenses, 2),
                "net_savings": round(remaining_balance, 2),
                "remaining_balance": round(remaining_balance, 2),
                "actual_monthly_savings": round(actual_monthly_savings, 2),
                "total_accumulated_savings": round(total_accumulated_savings, 2),
                "monthly_savings_goal": round(monthly_savings_goal, 2),
                "savings_goal_progress_pct": round(goal_progress_pct, 1),
                "savings_rate_percent": round(savings_rate, 1),
                "health_score": health_score.get("score", 75),
                "health_rating": health_score.get("rating", "Good"),
                "forecasted_month_end_spend": round(forecast.get("predicted_total", expenses), 2)
            },
            "top_spending_categories": top_categories,
            "budget_compliance": budget_adherence,
            "transaction_count": len(transactions),
            "ai_verdict": (
                f"Financial health is currently {health_score.get('rating')} ({health_score.get('score')}/100). "
                f"Remaining balance is ${remaining_balance:.2f}; "
                f"{f'actual monthly savings rate is {savings_rate:.1f}% (${actual_monthly_savings:.2f}). ' if has_savings else 'no actual savings logged this month (Savings Behaviour: Unavailable). '}"
                f"{'Top spending area is ' + top_categories[0]['category'] + ' at $' + str(top_categories[0]['amount']) + '.' if top_categories else ''} "
                f"Maintain steady discipline on discretionary expenses to hit your monthly goals."
            )
        }


report_generator = FinancialReportGenerator()
