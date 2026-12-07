"""
MoneyMind AI Financial Advisor Engine
Provides context-aware conversational finance advice, smart spending alerts,
budget optimization tips, and personalized recommendations.
"""

from typing import List, Dict, Any
from datetime import datetime


class FinancialAdvisorAgent:
    def __init__(self):
        pass

    def generate_proactive_insights(self, user_name: str, income: float, expenses: float, 
                                     transactions: List[Dict[str, Any]], budgets: List[Dict[str, Any]],
                                     forecast: Dict[str, Any], anomalies: List[Dict[str, Any]]) -> List[Dict[str, Any]]:
        insights = []

        # 1. Budget Alerts
        for b in budgets:
            category = b.get("category", "")
            limit = float(b.get("limit", 0))
            spent = float(b.get("spent", 0))
            if limit > 0:
                pct = (spent / limit) * 100
                if pct >= 100:
                    insights.append({
                        "id": f"budget-over-{category}",
                        "type": "ALERT",
                        "title": f"Budget Exceeded: {category}",
                        "message": f"You have spent ${spent:.2f} ({pct:.0f}%) of your ${limit:.2f} {category} budget. Try freezing non-essential {category} expenses.",
                        "icon": "warning",
                        "severity": "CRITICAL"
                    })
                elif pct >= 80:
                    insights.append({
                        "id": f"budget-warn-{category}",
                        "type": "WARNING",
                        "title": f"Approaching Limit: {category}",
                        "message": f"You have used {pct:.0f}% of your ${limit:.2f} {category} budget with days remaining.",
                        "icon": "bell",
                        "severity": "WARNING"
                    })

        # 2. Anomaly Alert
        if anomalies:
            top_anomaly = anomalies[0]
            insights.append({
                "id": "anomaly-detected",
                "type": "ANOMALY",
                "title": "Unusual Expense Detected",
                "message": f"{top_anomaly.get('reason')} on {top_anomaly.get('date')} ({top_anomaly.get('title')}: ${top_anomaly.get('amount')}).",
                "icon": "activity",
                "severity": "INFO"
            })

        # 3. Forecast Insight
        pred_total = forecast.get("predicted_total", 0)
        if income > 0 and pred_total > income:
            diff = pred_total - income
            insights.append({
                "id": "forecast-overspend",
                "type": "PREDICTION",
                "title": "Deficit Forecast Alert",
                "message": f"Based on your daily velocity (${forecast.get('daily_velocity', 0)}/day), MoneyMind projects you may overspend by ${diff:.2f} by month-end.",
                "icon": "trending-up",
                "severity": "CRITICAL"
            })
        elif income > 0:
            savings_proj = income - pred_total
            insights.append({
                "id": "forecast-savings",
                "type": "PREDICTION",
                "title": "Positive Savings Trajectory",
                "message": f"You are on track to save approximately ${savings_proj:.2f} this month! Consider transferring this into an investment or emergency fund.",
                "icon": "shield-check",
                "severity": "POSITIVE"
            })

        # 4. Smart Rules (50/30/20)
        if income > 0:
            savings_rate = (income - expenses) / income
            if savings_rate < 0.15:
                insights.append({
                    "id": "rule-savings",
                    "type": "TIP",
                    "title": "Smart Tip: 50/30/20 Rule",
                    "message": "Aim to allocate 50% to Needs, 30% to Wants, and at least 20% to Savings. Trimming small daily subscriptions can boost your savings by 5-10%.",
                    "icon": "sparkles",
                    "severity": "INFO"
                })

        return insights

    def answer_query(self, user_name: str, message: str, income: float, expenses: float,
                     transactions: List[Dict[str, Any]], budgets: List[Dict[str, Any]],
                     forecast: Dict[str, Any], health_score: Dict[str, Any]) -> str:
        q = message.lower().strip()
        net = income - expenses
        savings_pct = (net / income * 100) if income > 0 else 0
        pred_total = forecast.get("predicted_total", expenses)

        # Keyword matching and intelligent financial logic
        if any(w in q for w in ["hello", "hi", "hey"]):
            return f"Hello {user_name}! I'm your MoneyMind AI Financial Advisor. How can I help you optimize your money today? You can ask me about your spending forecast, budget health, savings tips, or whether you can afford an upcoming purchase!"

        elif any(w in q for w in ["forecast", "predict", "end of month", "projection", "how much will i spend"]):
            return (f"📊 **Spending Forecast & Projections**:\n"
                    f"• Current Total Spent: **${expenses:,.2f}**\n"
                    f"• Predicted Month-End Spend: **${pred_total:,.2f}**\n"
                    f"• Daily Spending Velocity: **${forecast.get('daily_velocity', 0):,.2f} / day**\n"
                    f"• Projected Month-End Net: **${(income - pred_total):,.2f}**\n"
                    f"{'⚠️ Warning: You are projected to exceed your current income. Review discretionary spending!' if pred_total > income else '✅ Good news: You are projected to stay under budget!'}")

        elif any(w in q for w in ["budget", "category", "limits"]):
            budget_summary = []
            for b in budgets:
                cat = b.get("category")
                limit = float(b.get("limit", 0))
                spent = float(b.get("spent", 0))
                pct = (spent / limit * 100) if limit > 0 else 0
                status_emoji = "🔴 Over" if pct > 100 else ("🟡 Close" if pct > 80 else "🟢 Safe")
                budget_summary.append(f"• **{cat}**: ${spent:,.2f} / ${limit:,.2f} ({pct:.0f}%) {status_emoji}")
            
            return ("📋 **Budget Status Breakdown**:\n" + "\n".join(budget_summary) + 
                    "\n\n*Tip: Tap 'Manage Budget' on your dashboard to adjust category caps.*")

        elif any(w in q for w in ["afford", "can i buy", "purchase", "shopping"]):
            import re
            numbers = re.findall(r"\$?\s*(\d+(?:\.\d{1,2})?)", q)
            if numbers:
                target_amt = float(numbers[0])
                remaining_safe = max(0, income - pred_total)
                if target_amt <= remaining_safe * 0.4:
                    return (f"✅ **Purchase Analysis**: Yes! Spending **${target_amt:,.2f}** is well within your safe discretionary buffer of **${remaining_safe:,.2f}** remaining this month. It will not jeopardize your budget.")
                elif target_amt <= remaining_safe:
                    return (f"⚠️ **Purchase Analysis**: You can afford **${target_amt:,.2f}**, but it consumes {((target_amt/remaining_safe)*100):.0f}% of your remaining projected savings (${remaining_safe:,.2f}). Make sure it's essential.")
                else:
                    return (f"🛑 **Purchase Analysis**: Not recommended right now. A **${target_amt:,.2f}** purchase exceeds your projected surplus (${remaining_safe:,.2f}) and could push you into deficit.")
            return "To check affordability, please specify the price (e.g. 'Can I afford a $150 jacket?')."

        elif any(w in q for w in ["save", "saving", "invest", "tip", "reduce"]):
            return (f"💡 **AI Money-Saving Recommendations for {user_name}**:\n"
                    f"1. **The 50/30/20 Blueprint**: Aim for 50% Needs, 30% Wants, 20% Savings. Right now your savings rate is **{savings_pct:.1f}%**.\n"
                    f"2. **Audit Recurring Subscriptions**: Review monthly auto-renewals in Entertainment and Utilities.\n"
                    f"3. **Meal Prep & Dining Out Cap**: Dining out is often the #1 source of unbudgeted leakage.\n"
                    f"4. **Emergency Fund First**: Strive to build a 3-6 month liquid safety reserve.")

        elif any(w in q for w in ["score", "health", "rating"]):
            return (f"🏆 **Financial Health Score: {health_score.get('score')}/100 ({health_score.get('rating')})**\n"
                    f"• Savings Discipline: {health_score.get('breakdown', {}).get('savings_discipline')}/40\n"
                    f"• Budget Adherence: {health_score.get('breakdown', {}).get('budget_control')}/35\n"
                    f"• Expense-to-Income: {health_score.get('breakdown', {}).get('expense_ratio')}/25\n\n"
                    f"{'Keep up the fantastic financial discipline!' if health_score.get('score', 0) >= 75 else 'You can improve your score by keeping category expenses under 80% of limit.'}")

        elif any(w in q for w in ["balance", "total", "income", "expense"]):
            return (f"💰 **Financial Overview for {user_name}**:\n"
                    f"• Total Income: **${income:,.2f}**\n"
                    f"• Total Expenses: **${expenses:,.2f}**\n"
                    f"• Net Balance / Savings: **${net:,.2f}**\n"
                    f"• Current Savings Rate: **{savings_pct:.1f}%**")

        else:
            return (f"I understand! Here is what I can do for you in MoneyMind:\n"
                    f"• Type **'forecast'** to see machine-learning spending projections.\n"
                    f"• Type **'can I afford $X'** to test a planned purchase.\n"
                    f"• Type **'budget'** for category compliance status.\n"
                    f"• Type **'tips'** for tailored ways to maximize your savings.")


advisor_agent = FinancialAdvisorAgent()
