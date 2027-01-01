"""
MoneyMind AI Financial Advisor Engine
Generates explainable, prioritised recommendations and context-aware chatbot answers
backed by the shared financial_analysis service.
"""

import re
from typing import Any, Dict, List, Optional

from financial_analysis import analyze_user_finances


_PRIORITY_RANK = {"High": 0, "Medium": 1, "Low": 2}


def _fmt(amount: float, cur: str) -> str:
    return f"{cur}{amount:,.2f}"


def _make_recommendation(
    rec_id: str,
    rec_type: str,
    title: str,
    priority: str,
    detected_behaviour: str,
    supporting_data: str,
    explanation: str,
    suggested_action: str,
    expected_benefit: str,
    icon: str = "sparkles",
    severity: str = "INFO",
) -> Dict[str, Any]:
    return {
        "id": rec_id,
        "type": rec_type,
        "title": title,
        "message": f"{explanation} {suggested_action}".strip(),
        "icon": icon,
        "severity": severity,
        "priority": priority,
        "detected_behaviour": detected_behaviour,
        "supporting_data": supporting_data,
        "explanation": explanation,
        "suggested_action": suggested_action,
        "expected_benefit": expected_benefit,
        "fingerprint": f"{rec_id}:{supporting_data}",
    }


class FinancialAdvisorAgent:
    def __init__(self):
        pass

    def generate_recommendations_from_analysis(
        self,
        analysis: Dict[str, Any],
        max_items: int = 5,
    ) -> List[Dict[str, Any]]:
        cur = analysis.get("currency_symbol", "RM")
        if not analysis.get("has_transactions") and not analysis.get("has_savings_records"):
            return []

        recommendations: List[Dict[str, Any]] = []
        m_income = float(analysis.get("monthly_income", 0.0))
        m_expenses = float(analysis.get("monthly_expenses", 0.0))
        m_remaining = float(analysis.get("monthly_remaining_balance", 0.0))
        sorted_cats = analysis.get("sorted_categories", [])
        cat_changes = analysis.get("category_changes", [])
        exceeded = analysis.get("exceeded_budgets", [])
        approaching = analysis.get("approaching_budgets", [])
        anomalies = analysis.get("anomalies", [])
        forecast = analysis.get("forecast", {})
        health = analysis.get("health_score", {})

        actual_sav = float(analysis.get("actual_monthly_savings", 0.0))
        sav_goal = float(analysis.get("monthly_savings_goal", 0.0))
        goal_pct = float(analysis.get("goal_progress_pct", 0.0))
        has_sav = bool(analysis.get("has_savings_records", False))
        non_essential_amt = float(analysis.get("spending_classes", {}).get("non_essential", 0.0))

        # 1. Overspending: Expenses exceed income (High)
        if m_income > 0 and m_expenses > m_income:
            deficit = m_expenses - m_income
            top_cat = sorted_cats[0] if sorted_cats else None
            trim_target = round(min(deficit, top_cat["amount"] * 0.2), 2) if top_cat else round(deficit * 0.5, 2)
            recommendations.append(
                _make_recommendation(
                    rec_id="overspending-deficit",
                    rec_type="ALERT",
                    title="Expenses Exceed Monthly Income",
                    priority="High",
                    detected_behaviour="Overspending (expenses exceed income)",
                    supporting_data=f"Expenses {_fmt(m_expenses, cur)} vs Income {_fmt(m_income, cur)} (deficit {_fmt(deficit, cur)})",
                    explanation=f"Your spending is {_fmt(deficit, cur)} higher than your income, leaving no buffer for savings.",
                    suggested_action=(
                        f"Trim discretionary spending by at least {_fmt(trim_target, cur)}"
                        + (f" starting with {top_cat['category']} ({_fmt(top_cat['amount'], cur)})." if top_cat else ".")
                    ),
                    expected_benefit=f"Reduces your monthly deficit by {_fmt(trim_target, cur)} and helps restore positive cashflow.",
                    icon="warning",
                    severity="CRITICAL",
                )
            )

        # 2. Budget Exceeded (High)
        for b in exceeded[:2]:
            over_by = b["spent"] - b["limit"]
            recommendations.append(
                _make_recommendation(
                    rec_id=f"budget-over-{b['category'].lower().replace(' ', '-')}",
                    rec_type="ALERT",
                    title=f"Budget Exceeded: {b['category']}",
                    priority="High",
                    detected_behaviour=f"Budget exceeded in {b['category']}",
                    supporting_data=f"{_fmt(b['spent'], cur)} spent vs {_fmt(b['limit'], cur)} limit ({b['usage_pct']:.0f}%)",
                    explanation=f"Your {b['category']} spending is {_fmt(over_by, cur)} above your planned cap.",
                    suggested_action=f"Pause non-essential {b['category']} purchases for the rest of the month or adjust next month's limit realistically.",
                    expected_benefit=f"Prevents further {_fmt(over_by, cur)}+ budget overrun and protects your remaining balance.",
                    icon="warning",
                    severity="CRITICAL",
                )
            )

        # 3. Approaching Budget Limit (Medium)
        for b in approaching[:1]:
            recommendations.append(
                _make_recommendation(
                    rec_id=f"budget-warn-{b['category'].lower().replace(' ', '-')}",
                    rec_type="WARNING",
                    title=f"Approaching Limit: {b['category']}",
                    priority="Medium",
                    detected_behaviour=f"{b['category']} budget is nearing its limit",
                    supporting_data=f"{_fmt(b['spent'], cur)} / {_fmt(b['limit'], cur)} ({b['usage_pct']:.0f}% used, {_fmt(b['remaining'], cur)} left)",
                    explanation=f"Only {_fmt(b['remaining'], cur)} remains in your {b['category']} budget.",
                    suggested_action=f"Keep remaining {b['category']} spending under {_fmt(b['remaining'], cur)} until month-end.",
                    expected_benefit="Keeps your Budget Control score high and avoids an over-budget penalty.",
                    icon="bell",
                    severity="WARNING",
                )
            )

        # 4. Increasing Month-over-Month Expenses or Unusual Category Spike (Medium)
        prev_exp = float(analysis.get("previous_month_expenses", 0.0))
        exp_delta = float(analysis.get("expense_delta", 0.0))
        exp_delta_pct = float(analysis.get("expense_delta_pct", 0.0))
        if prev_exp > 0 and analysis.get("has_current_month_transactions") and exp_delta_pct >= 15.0:
            recommendations.append(
                _make_recommendation(
                    rec_id="increasing-expenses-mom",
                    rec_type="TREND",
                    title="Monthly Expenses Increasing",
                    priority="Medium",
                    detected_behaviour="Increasing expenses compared with last month",
                    supporting_data=f"{_fmt(m_expenses, cur)} this month vs {_fmt(prev_exp, cur)} last month (+{exp_delta_pct:.1f}%)",
                    explanation=f"Total spending rose by {_fmt(exp_delta, cur)} compared with last month, reducing funds available to save.",
                    suggested_action=f"Aim to trim {_fmt(round(exp_delta * 0.5, 2), cur)} from variable categories next month.",
                    expected_benefit="Brings monthly spending back toward your previous baseline.",
                    icon="trending-up",
                    severity="WARNING",
                )
            )

        spiking_cat = next((c for c in cat_changes if c["pct_change"] >= 25.0 and c["delta"] >= 20.0), None)
        if spiking_cat:
            cut_amt = round(max(20.0, spiking_cat["delta"] * 0.5), 2)
            recommendations.append(
                _make_recommendation(
                    rec_id=f"cat-spike-{spiking_cat['category'].lower().replace(' ', '-')}",
                    rec_type="TREND",
                    title=f"Reduce {spiking_cat['category']} Expenses",
                    priority="Medium",
                    detected_behaviour=f"{spiking_cat['category']} spending is above your previous month level",
                    supporting_data=f"{_fmt(spiking_cat['current_amount'], cur)} this month vs {_fmt(spiking_cat['previous_amount'], cur)} last month (+{_fmt(spiking_cat['delta'], cur)})",
                    explanation=f"{spiking_cat['category']} expenses increased by {_fmt(spiking_cat['delta'], cur)} ({spiking_cat['pct_change']:.0f}%), reducing what stays available for savings.",
                    suggested_action=f"Consider reducing {spiking_cat['category']} spending by {_fmt(cut_amt, cur)} next month.",
                    expected_benefit=f"Frees up {_fmt(cut_amt, cur)} for your monthly savings goal or essentials.",
                    icon="activity",
                    severity="WARNING",
                )
            )

        # 5. Poor Savings Habit / Goal Gap (Medium)
        if sav_goal > 0 and actual_sav < sav_goal:
            remaining_to_goal = sav_goal - actual_sav
            recommendations.append(
                _make_recommendation(
                    rec_id="savings-goal-gap",
                    rec_type="SAVINGS",
                    title="Close Monthly Savings Goal Gap",
                    priority="Medium",
                    detected_behaviour="Actual savings are below your monthly savings goal",
                    supporting_data=f"{_fmt(actual_sav, cur)} saved of {_fmt(sav_goal, cur)} goal ({goal_pct:.1f}%)",
                    explanation=f"You have achieved {goal_pct:.1f}% of your target and still need {_fmt(remaining_to_goal, cur)} to hit your goal.",
                    suggested_action=(
                        f"Transfer {_fmt(remaining_to_goal, cur)} into Savings Management"
                        + (f" (your remaining balance is {_fmt(m_remaining, cur)})." if m_remaining >= remaining_to_goal else " by trimming non-essential spending.")
                    ),
                    expected_benefit="Helps you reach 100% of your monthly goal and improves your Savings Behaviour score.",
                    icon="sparkles",
                    severity="INFO",
                )
            )
        elif not has_sav and m_income > 0:
            suggested_target = round(m_income * 0.20, 2)
            recommendations.append(
                _make_recommendation(
                    rec_id="savings-unrecorded",
                    rec_type="SAVINGS",
                    title="Record Your Actual Monthly Savings",
                    priority="Medium",
                    detected_behaviour="No actual savings contributions recorded this month",
                    supporting_data=f"Monthly income {_fmt(m_income, cur)}, actual savings {_fmt(0.0, cur)} (Savings Behaviour: Unavailable)",
                    explanation="Remaining balance is not counted as savings. Without recorded savings, Savings Behaviour cannot be scored.",
                    suggested_action=f"Log intentional savings transfers in Budget → Savings (20% target is {_fmt(suggested_target, cur)}).",
                    expected_benefit="Unlocks your Savings Behaviour score and tracks real progress toward financial goals.",
                    icon="sparkles",
                    severity="INFO",
                )
            )
        elif has_sav and m_income > 0 and float(health.get("savings_rate_pct", 0.0)) < 15.0:
            target_20 = round(m_income * 0.20, 2)
            extra_needed = max(0.0, target_20 - actual_sav)
            recommendations.append(
                _make_recommendation(
                    rec_id="savings-rate-low",
                    rec_type="SAVINGS",
                    title="Boost Monthly Savings Rate",
                    priority="Medium",
                    detected_behaviour="Actual savings rate is below the 20% benchmark",
                    supporting_data=f"{_fmt(actual_sav, cur)} saved ({health.get('savings_rate_pct', 0.0):.1f}% of {_fmt(m_income, cur)} income)",
                    explanation=f"Saving below 15% slows emergency-fund growth and lowers your Financial Health Score.",
                    suggested_action=f"Add {_fmt(extra_needed, cur)} more to savings" + (f" (for example from {_fmt(non_essential_amt, cur)} in non-essential spend)." if non_essential_amt > 0 else "."),
                    expected_benefit="Raises your Savings Behaviour score to 100/100 at the 20% savings rate.",
                    icon="sparkles",
                    severity="INFO",
                )
            )

        # 6. High Category Concentration (Medium/Low)
        if sorted_cats and m_expenses > 0 and not spiking_cat:
            top_cat = sorted_cats[0]
            if top_cat["percentage"] >= 45.0 and len(sorted_cats) >= 2:
                cut = round(top_cat["amount"] * 0.10, 2)
                recommendations.append(
                    _make_recommendation(
                        rec_id=f"high-cat-{top_cat['category'].lower().replace(' ', '-')}",
                        rec_type="TIP",
                        title=f"High Concentration in {top_cat['category']}",
                        priority="Low",
                        detected_behaviour=f"{top_cat['category']} accounts for a large share of total spending",
                        supporting_data=f"{_fmt(top_cat['amount'], cur)} ({top_cat['percentage']:.1f}% of {_fmt(m_expenses, cur)} expenses)",
                        explanation=f"Nearly half of your expenses go to {top_cat['category']}.",
                        suggested_action=f"Review {top_cat['category']} transactions and aim to trim 10% ({_fmt(cut, cur)}).",
                        expected_benefit=f"Saves {_fmt(cut, cur)} per month without disrupting other categories.",
                        icon="sparkles",
                        severity="INFO",
                    )
                )

        # 7. Real ML Anomaly (Medium) — only when IsolationForest/IQR had >= 4 txs
        if anomalies:
            top_anom = anomalies[0]
            recommendations.append(
                _make_recommendation(
                    rec_id=f"anomaly-{top_anom.get('id', 'latest')}",
                    rec_type="ANOMALY",
                    title=f"Unusual Transaction: {top_anom.get('title', 'Expense')}",
                    priority="Medium",
                    detected_behaviour="Statistical outlier detected in expense history",
                    supporting_data=f"{_fmt(float(top_anom.get('amount', 0.0)), cur)} in {top_anom.get('category', 'General')} on {top_anom.get('date', '')}",
                    explanation=str(top_anom.get("reason", "Significantly above your typical transaction size.")),
                    suggested_action="Verify this transaction and confirm whether it was a one-off purchase or needs a budget adjustment.",
                    expected_benefit="Helps catch unexpected spending spikes early before month-end.",
                    icon="activity",
                    severity="WARNING",
                )
            )

        # 8. Healthy Financial Behaviour / Decreased Category Spend (Low)
        decreased_cat = next((c for c in cat_changes if c["pct_change"] <= -15.0 and abs(c["delta"]) >= 15.0), None)
        if decreased_cat:
            recommendations.append(
                _make_recommendation(
                    rec_id=f"cat-improved-{decreased_cat['category'].lower().replace(' ', '-')}",
                    rec_type="ACHIEVEMENT",
                    title=f"{decreased_cat['category']} Spending Decreased",
                    priority="Low",
                    detected_behaviour=f"Positive spending reduction in {decreased_cat['category']}",
                    supporting_data=f"{_fmt(decreased_cat['current_amount'], cur)} this month vs {_fmt(decreased_cat['previous_amount'], cur)} last month ({decreased_cat['pct_change']:.0f}%)",
                    explanation=f"You spent {_fmt(abs(decreased_cat['delta']), cur)} less on {decreased_cat['category']} than last month.",
                    suggested_action="Keep maintaining this habit and consider moving part of the savings into your savings goal.",
                    expected_benefit="Locks in lower monthly expenses and accelerates your savings progress.",
                    icon="shield-check",
                    severity="POSITIVE",
                )
            )
        elif "healthy_financial_behaviour" in analysis.get("behaviours", []):
            recommendations.append(
                _make_recommendation(
                    rec_id="healthy-habit",
                    rec_type="ACHIEVEMENT",
                    title="Healthy Spending & Savings Discipline",
                    priority="Low",
                    detected_behaviour="Healthy financial behaviour across expenses, budgets, and savings",
                    supporting_data=f"Expenses {_fmt(m_expenses, cur)} within {_fmt(m_income, cur)} income; {health.get('savings_rate_pct', 0.0):.1f}% actual savings rate",
                    explanation="You are staying within budgets and meeting the 20%+ actual savings benchmark.",
                    suggested_action="Maintain your current category limits and continue logging savings consistently.",
                    expected_benefit="Keeps your Financial Health Score in the Excellent range.",
                    icon="shield-check",
                    severity="POSITIVE",
                )
            )

        # Deduplicate by fingerprint and sort High -> Medium -> Low
        deduped: Dict[str, Dict[str, Any]] = {}
        for rec in recommendations:
            fp = rec["fingerprint"]
            if fp not in deduped:
                deduped[fp] = rec

        ordered = sorted(
            deduped.values(),
            key=lambda r: _PRIORITY_RANK.get(r.get("priority", "Low"), 2),
        )
        return ordered[:max_items]

    def generate_proactive_insights(
        self,
        user_name: str,
        income: float,
        expenses: float,
        transactions: List[Dict[str, Any]],
        budgets: List[Dict[str, Any]],
        forecast: Dict[str, Any],
        anomalies: List[Dict[str, Any]],
        savings_summary: Optional[Dict[str, Any]] = None,
        currency_symbol: str = "RM",
        health_score: Optional[Dict[str, Any]] = None,
    ) -> List[Dict[str, Any]]:
        analysis = analyze_user_finances(
            transactions=transactions,
            budgets=budgets,
            savings_summary=savings_summary or {},
            forecast=forecast,
            anomalies=anomalies,
            health_score=health_score or {},
            currency_symbol=currency_symbol,
        )
        return self.generate_recommendations_from_analysis(analysis)

    def _resolve_context_category(
        self,
        query: str,
        history: List[Dict[str, str]],
        analysis: Dict[str, Any],
    ) -> Optional[str]:
        q_low = query.lower()
        known_cats = [c["category"] for c in analysis.get("sorted_categories", [])] + [
            b["category"] for b in analysis.get("budgets", [])
        ]
        # 1. Explicit category mention in current query
        alias_map = {
            "food": "Food & Dining",
            "dining": "Food & Dining",
            "lunch": "Food & Dining",
            "dinner": "Food & Dining",
            "breakfast": "Food & Dining",
            "meal": "Food & Dining",
            "meals": "Food & Dining",
            "coffee": "Food & Dining",
            "cafe": "Food & Dining",
            "restaurant": "Food & Dining",
            "eat": "Food & Dining",
            "eating": "Food & Dining",
            "snack": "Food & Dining",
            "groceries": "Food & Dining",
            "grocery": "Food & Dining",
            "transport": "Transportation",
            "transportation": "Transportation",
            "petrol": "Transportation",
            "fuel": "Transportation",
            "gas": "Transportation",
            "grab": "Transportation",
            "parking": "Transportation",
            "toll": "Transportation",
            "bus": "Transportation",
            "train": "Transportation",
            "mrt": "Transportation",
            "lrt": "Transportation",
            "bills": "Bills & Utilities",
            "bill": "Bills & Utilities",
            "utilities": "Bills & Utilities",
            "utility": "Bills & Utilities",
            "electricity": "Bills & Utilities",
            "electric": "Bills & Utilities",
            "tnb": "Bills & Utilities",
            "water": "Bills & Utilities",
            "internet": "Bills & Utilities",
            "unifi": "Bills & Utilities",
            "wifi": "Bills & Utilities",
            "telco": "Bills & Utilities",
            "housing": "Housing",
            "rent": "Housing",
            "rental": "Housing",
            "mortgage": "Housing",
            "hostel": "Housing",
            "apartment": "Housing",
            "shopping": "Shopping",
            "clothes": "Shopping",
            "clothing": "Shopping",
            "shoes": "Shopping",
            "shopee": "Shopping",
            "lazada": "Shopping",
            "mall": "Shopping",
            "entertainment": "Entertainment",
            "movie": "Entertainment",
            "movies": "Entertainment",
            "cinema": "Entertainment",
            "netflix": "Entertainment",
            "spotify": "Entertainment",
            "game": "Entertainment",
            "games": "Entertainment",
            "gaming": "Entertainment",
            "streaming": "Entertainment",
            "education": "Education",
            "educational": "Education",
            "tuition": "Education",
            "school": "Education",
            "college": "Education",
            "university": "Education",
            "course": "Education",
            "textbook": "Education",
            "study": "Education",
            "healthcare": "Healthcare",
            "health care": "Healthcare",
            "medical": "Healthcare",
            "doctor": "Healthcare",
            "clinic": "Healthcare",
            "hospital": "Healthcare",
            "medicine": "Healthcare",
            "pharmacy": "Healthcare",
            "dental": "Healthcare",
        }
        for cat in known_cats:
            if cat.lower() in q_low:
                return cat
        for alias, target in alias_map.items():
            if re.search(rf"\b{re.escape(alias)}\b", q_low):
                return target

        # 2. Pronoun / follow-up reference resolved from recent conversation history
        if any(p in q_low for p in ["it", "that category", "those expenses", "that one", "how can i reduce", "cut it", "spend on it"]):
            for msg in reversed(history):
                text_low = str(msg.get("text", "")).lower()
                for cat in known_cats:
                    if cat.lower() in text_low:
                        return cat
                for alias, target in alias_map.items():
                    if re.search(rf"\b{re.escape(alias)}\b", text_low):
                        return target
        return None

    def _detect_intent(self, q: str, context_cat: Optional[str]) -> str:
        if any(w in q for w in ["hello", "hi ", "hey", "good morning", "good afternoon", "good evening"]) or q in ("hi", "hello", "hey"):
            return "greeting"
        if any(w in q for w in ["thank you", "thanks", "thank u", "thx", "appreciate"]):
            return "thanks"
        if any(p in q for p in ["what can you do", "how do you work", "help me with", "who are you"]) or q == "help":
            return "help"
        if any(w in q for w in ["afford", "can i buy", "should i buy", "can i spend", "purchase"]):
            return "affordability"

        # Advisory intents take priority over generic data keywords like "health" or "save"
        if any(p in q for p in [
            "improve my savings", "savings behaviour", "savings behavior", "how can i save", "save more",
            "save money", "increase savings", "increase my savings", "build savings", "grow my savings",
            "saving strategy", "saving tips", "savings tips", "savings plan", "emergency fund",
            "how much should i save", "saving habit", "savings habit"
        ]):
            return "save_more_advice"
        if any(p in q for p in [
            "improvement plan", "action plan", "focus on first", "focus on next month", "what should i focus",
            "how can i improve", "improve my financial health", "improve my finances", "improve my budget",
            "financial plan", "what should i do", "what can i do", "manage my money", "fix my finances",
            "recommend", "suggestion", "suggestions", "advice", "tip", "tips", "what should i improve",
            "next month"
        ]):
            return "action_plan"
        if any(p in q for p in [
            "biggest problem", "problems with my", "problem with", "what is wrong", "what's wrong", "whats wrong",
            "why is my score low", "why is my financial health score low", "why is my financial health low",
            "why is my score", "score so low", "low score", "bad habit", "bad habits",
            "spending habit", "spending habits", "weakness", "weaknesses", "mistake", "mistakes",
            "doing wrong", "issues with"
        ]):
            return "diagnose_problems"
        if any(p in q for p in [
            "overspend", "overspending", "reduce", "cut down", "cut back", "cut my", "lower my",
            "spend less", "spending too much", "spend too much", "control my spending", "control spending",
            "trim", "minimize", "minimise", "curb", "stop spending", "wasting money", "unnecessary"
        ]):
            return "reduce_expenses_advice"

        # Informational & analytical intents
        if any(w in q for w in ["unusual", "anomaly", "anomalies", "strange", "weird", "spike", "outlier"]):
            return "anomaly_check"
        if context_cat and any(w in q for w in [
            "left", "remaining", "budget", "spend", "spent", "how much", "total",
            "cost", "expense", "expenses", "status", "limit", "over", "exceeded", "check"
        ]):
            return "category_status"
        if any(w in q for w in [
            "compare", "last month", "previous month", "trend", "month over month", "mom",
            "vs last month", "versus last month", "than last month", "difference", "increased", "decreased"
        ]):
            return "comparison"
        if any(w in q for w in [
            "most", "highest", "top category", "top spending", "biggest expense", "largest expense",
            "why are my expenses", "so high", "where does my money go", "where did my money go",
            "spending breakdown", "breakdown", "spent the most", "main expense"
        ]):
            return "top_spending"
        if any(w in q for w in [
            "forecast", "predict", "end of month", "month-end", "month end", "projection",
            "how much will i spend", "estimate", "estimated", "rest of the month", "daily average", "per day"
        ]):
            return "forecast"
        if any(w in q for w in [
            "budget", "budgets", "exceeded", "over budget", "limit", "limits",
            "within my budget", "cap", "caps"
        ]):
            return "budget_status"
        if any(w in q for w in ["save", "saved", "saving", "savings", "goal", "target", "progress"]):
            return "savings_status"
        if any(w in q for w in ["score", "health", "rating", "how am i doing", "grade", "performance"]):
            return "health_score_info"
        if any(w in q for w in [
            "spend", "spent", "balance", "income", "earn", "earned", "salary",
            "expense", "expenses", "summary", "overview", "cashflow", "cash flow",
            "how much", "total", "remaining", "left", "recap"
        ]):
            return "spending_overview"
        return "fallback"

    def _build_problem_findings(self, shared: Dict[str, Any], health_score: Dict[str, Any], cur: str) -> List[str]:
        findings: List[str] = []
        m_inc = float(shared["monthly_income"])
        m_exp = float(shared["monthly_expenses"])
        exceeded = shared.get("exceeded_budgets", [])
        approaching = shared.get("approaching_budgets", [])
        cat_changes = shared.get("category_changes", [])
        sorted_cats = shared.get("sorted_categories", [])
        actual_sav = float(shared.get("actual_monthly_savings", 0.0))
        sav_goal = float(shared.get("monthly_savings_goal", 0.0))
        has_sav = bool(shared.get("has_savings_records", False))
        sav_status = health_score.get("savings_behaviour_status", "Unavailable")
        sav_rate = float(health_score.get("savings_rate_pct", 0.0)) if has_sav else 0.0

        if m_inc > 0 and m_exp > m_inc:
            deficit = m_exp - m_inc
            findings.append(
                f"You are spending more than you earn right now ({_fmt(m_exp, cur)} spent vs {_fmt(m_inc, cur)} income, leaving a {_fmt(deficit, cur)} shortfall)."
            )
        for b in exceeded[:2]:
            over_by = b["spent"] - b["limit"]
            findings.append(
                f"Your {b['category']} spending ({_fmt(b['spent'], cur)}) went over its {_fmt(b['limit'], cur)} budget by {_fmt(over_by, cur)}."
            )
        spiking = next((c for c in cat_changes if c["pct_change"] >= 20.0 and c["delta"] >= 20.0), None)
        if spiking:
            findings.append(
                f"Your {spiking['category']} expenses jumped from {_fmt(spiking['previous_amount'], cur)} last month to {_fmt(spiking['current_amount'], cur)} this month."
            )
        elif sorted_cats and m_exp > 0 and sorted_cats[0]["percentage"] >= 40.0:
            top = sorted_cats[0]
            findings.append(
                f"{top['category']} takes up {top['percentage']:.0f}% of your spending ({_fmt(top['amount'], cur)}), which leaves less room for other needs and savings."
            )
        if approaching:
            b = approaching[0]
            findings.append(
                f"Your {b['category']} budget is already {b['usage_pct']:.0f}% used ({_fmt(b['spent'], cur)} / {_fmt(b['limit'], cur)}) with {_fmt(b['remaining'], cur)} left."
            )
        if sav_status != "Available":
            findings.append(
                "You have not recorded any actual savings for this month yet, so your Savings Behaviour score cannot be measured."
            )
        elif sav_goal > 0 and actual_sav < sav_goal:
            gap = sav_goal - actual_sav
            findings.append(
                f"Your actual savings ({_fmt(actual_sav, cur)}) are {_fmt(gap, cur)} short of your {_fmt(sav_goal, cur)} monthly goal."
            )
        elif m_inc > 0 and sav_rate < 15.0:
            findings.append(
                f"Your current savings rate is {sav_rate:.1f}% ({_fmt(actual_sav, cur)} saved out of {_fmt(m_inc, cur)}), which is below the 20% target."
            )
        return findings

    def _build_action_steps(self, shared: Dict[str, Any], health_score: Dict[str, Any], cur: str) -> List[str]:
        steps: List[str] = []
        m_inc = float(shared["monthly_income"])
        m_exp = float(shared["monthly_expenses"])
        m_rem = float(shared["monthly_remaining_balance"])
        exceeded = shared.get("exceeded_budgets", [])
        sorted_cats = shared.get("sorted_categories", [])
        cat_changes = shared.get("category_changes", [])
        actual_sav = float(shared.get("actual_monthly_savings", 0.0))
        sav_goal = float(shared.get("monthly_savings_goal", 0.0))
        has_sav = bool(shared.get("has_savings_records", False))

        if exceeded:
            b = exceeded[0]
            over_by = b["spent"] - b["limit"]
            steps.append(
                f"Control your {b['category']} spending ({_fmt(b['spent'], cur)} vs {_fmt(b['limit'], cur)} budget) by trimming avoidable usage or about {_fmt(max(10.0, over_by), cur)} next month."
            )
        approaching = shared.get("approaching_budgets", [])
        if approaching:
            b = approaching[0]
            steps.append(
                f"Monitor {b['category']} closely — {_fmt(b['spent'], cur)} of your {_fmt(b['limit'], cur)} budget is already used, leaving {_fmt(b['remaining'], cur)} for the rest of the month."
            )
        spiking = next((c for c in cat_changes if c["pct_change"] >= 20.0 and c["delta"] >= 20.0), None)
        if spiking and (not exceeded or exceeded[0]["category"] != spiking["category"]):
            cut = round(max(20.0, spiking["delta"] * 0.5), 2)
            steps.append(
                f"Set a tighter cap on {spiking['category']} next month and aim to reduce it by {_fmt(cut, cur)} toward last month's level ({_fmt(spiking['previous_amount'], cur)})."
            )
        elif sorted_cats and m_exp > 0 and not exceeded:
            top = sorted_cats[0]
            cut = round(max(15.0, top["amount"] * 0.10), 2)
            steps.append(
                f"Trim about 10% ({_fmt(cut, cur)}) from {top['category']}, your largest expense ({_fmt(top['amount'], cur)})."
            )

        if m_inc > 0 and m_exp > m_inc:
            steps.append(
                f"Focus first on bringing total spending below your {_fmt(m_inc, cur)} income before setting aggressive savings targets."
            )
        elif not has_sav and m_inc > 0:
            target = sav_goal if sav_goal > 0 else round(m_inc * 0.15, 2)
            steps.append(
                f"Record an intentional savings transfer in Budget -> Savings (a realistic starting target is {_fmt(target, cur)})."
            )
        elif sav_goal > 0 and actual_sav < sav_goal:
            gap = sav_goal - actual_sav
            if m_rem >= gap:
                steps.append(
                    f"Move {_fmt(gap, cur)} from your {_fmt(m_rem, cur)} remaining balance into Savings Management to complete your {_fmt(sav_goal, cur)} goal."
                )
            else:
                steps.append(
                    f"Free up {_fmt(gap, cur)} from discretionary spending to close the gap to your {_fmt(sav_goal, cur)} savings goal."
                )
        elif m_inc > 0 and float(health_score.get("savings_rate_pct", 0.0)) < 20.0:
            target_20 = round(m_inc * 0.20, 2)
            extra = max(10.0, target_20 - actual_sav)
            steps.append(
                f"Try adding {_fmt(extra, cur)} more to savings next month to reach the 20% benchmark ({_fmt(target_20, cur)})."
            )

        if not steps:
            steps.append(
                "Keep logging transactions and savings consistently so I can track month-over-month habits and spot opportunities early."
            )
        return steps[:3]

    def answer_query(
        self,
        user_name: str,
        message: str,
        income: float,
        expenses: float,
        transactions: List[Dict[str, Any]],
        budgets: List[Dict[str, Any]],
        forecast: Dict[str, Any],
        health_score: Dict[str, Any],
        savings_summary: Optional[Dict[str, Any]] = None,
        history: Optional[List[Dict[str, str]]] = None,
        currency_symbol: str = "RM",
        analysis: Optional[Dict[str, Any]] = None,
    ) -> str:
        shared = analysis or analyze_user_finances(
            transactions=transactions,
            budgets=budgets,
            savings_summary=savings_summary or {},
            forecast=forecast,
            anomalies=[],
            health_score=health_score,
            currency_symbol=currency_symbol,
        )
        cur = shared.get("currency_symbol", currency_symbol)
        q = message.lower().strip()
        hist = history or []

        m_inc = float(shared["monthly_income"])
        m_exp = float(shared["monthly_expenses"])
        m_rem = float(shared["monthly_remaining_balance"])
        sorted_cats = shared["sorted_categories"]
        budget_list = shared["budgets"]
        exceeded = shared["exceeded_budgets"]
        actual_sav = float(shared["actual_monthly_savings"])
        total_sav = float(shared["total_accumulated_savings"])
        sav_goal = float(shared["monthly_savings_goal"])
        goal_pct = float(shared["goal_progress_pct"])
        has_sav = bool(shared["has_savings_records"])
        sav_rate = float(health_score.get("savings_rate_pct", 0.0)) if has_sav else 0.0
        sav_status = health_score.get("savings_behaviour_status", "Unavailable")
        pred_total = float(forecast.get("predicted_total", m_exp))

        context_cat = self._resolve_context_category(q, hist, shared)
        intent = self._detect_intent(q, context_cat)

        if intent == "greeting":
            return (
                f"Hi {user_name}! Ask me about your spending, category budgets, savings goals, "
                f"or how to improve your finances next month."
            )

        if intent == "thanks":
            return (
                f"You're welcome, {user_name}! Let me know anytime if you want to review your budgets, "
                f"spending trends, or savings plan."
            )

        if intent == "help":
            return (
                "I can analyze your real MoneyMind transactions, budgets, and savings to help you:\n"
                "- Build an action plan to improve your financial health\n"
                "- Spot overspending, budget overruns, and unusual expenses\n"
                "- Compare this month's spending with last month\n"
                "- Forecast month-end spending and check affordability\n"
                "- Suggest realistic savings targets and category cuts"
            )

        # Insufficient data guard for advisory/analytical requests
        if not shared["has_transactions"] and not has_sav and intent not in ("greeting", "thanks", "help", "fallback"):
            return (
                "I do not have enough transaction or savings records yet to give personalized numbers. "
                "Once you add or import your income, expenses, and savings, I can analyze your habits and build a tailored plan. "
                "For a strong start, try setting one monthly spending budget and a realistic savings target in Budget -> Savings."
            )

        if intent == "anomaly_check":
            anomalies = shared.get("anomalies", [])
            if not anomalies:
                return "No unusual spending spikes were detected in your recent transactions. Your expense pattern looks steady."
            lines = [
                f"- {a.get('category', 'General')}: {_fmt(float(a.get('amount', 0.0)), cur)} on {a.get('date', 'N/A')} ({a.get('reason', 'Unusually high expense')})"
                for a in anomalies[:3]
            ]
            return "I spotted the following unusual expense(s) in your records:\n\n" + "\n".join(lines)

        if intent == "action_plan":
            findings = self._build_problem_findings(shared, health_score, cur)
            steps = self._build_action_steps(shared, health_score, cur)
            if m_inc > 0 and m_exp <= m_inc:
                situation = (
                    f"So far you have earned {_fmt(m_inc, cur)} and spent {_fmt(m_exp, cur)}, "
                    f"leaving {_fmt(m_rem, cur)} remaining"
                    + (f" and {_fmt(actual_sav, cur)} recorded in actual savings." if has_sav else ", with no actual savings recorded this month yet.")
                )
            elif m_inc > 0:
                situation = (
                    f"Your current spending ({_fmt(m_exp, cur)}) is higher than your income ({_fmt(m_inc, cur)}), "
                    f"putting pressure on your cashflow."
                )
            else:
                situation = (
                    f"You have {_fmt(m_exp, cur)} in recorded expenses"
                    + (f" and {_fmt(actual_sav, cur)} in actual savings, " if has_sav else ", ")
                    + "but no monthly income is recorded yet."
                )

            improve_block = "\n".join(f"- {f}" for f in findings[:3]) if findings else "- Your spending and budgets look balanced; focus on maintaining consistency."
            action_block = "\n".join(f"{i + 1}. {s}" for i, s in enumerate(steps))

            if exceeded or (m_inc > 0 and m_exp > m_inc):
                benefit = "Following these steps will help bring expenses back under your limits, stop cashflow leakage, and lift your Budget Control and Financial Health Score next month."
            else:
                benefit = "Staying consistent with these targets will increase your actual savings rate and steadily improve your Financial Health Score next month."

            return (
                f"Your Financial Situation\n{situation}\n\n"
                f"What You Should Improve\n{improve_block}\n\n"
                f"Your Action Plan for Next Month\n{action_block}\n\n"
                f"Expected Improvement\n{benefit}"
            )

        if intent == "diagnose_problems":
            findings = self._build_problem_findings(shared, health_score, cur)
            steps = self._build_action_steps(shared, health_score, cur)
            if not findings:
                return (
                    f"Your finances look healthy overall ({_fmt(m_exp, cur)} spent out of {_fmt(m_inc, cur)} income, "
                    f"with no exceeded budgets). Keep logging actual savings and tracking categories regularly."
                )
            prob_lines = "\n".join(f"- {f}" for f in findings[:3])
            step_lines = "\n".join(f"{i + 1}. {s}" for i, s in enumerate(steps[:2]))
            return (
                f"Based on your records, here are the main areas holding your finances back:\n\n"
                f"{prob_lines}\n\n"
                f"Where to start:\n{step_lines}"
            )

        if intent == "reduce_expenses_advice":
            if context_cat:
                cat_spend = next((c for c in sorted_cats if c["category"].lower() == context_cat.lower()), None)
                cat_budget = next((b for b in budget_list if b["category"].lower() == context_cat.lower()), None)
                cat_change = next((c for c in shared["category_changes"] if c["category"].lower() == context_cat.lower()), None)
                if not cat_spend:
                    return f"You do not have any {context_cat} expenses recorded in the current period, so no reduction is needed there."
                cut = round(max(15.0, cat_spend["amount"] * 0.15), 2)
                target_cap = round(max(10.0, cat_spend["amount"] - cut), 2)
                trend_msg = (
                    f" That is up {_fmt(cat_change['delta'], cur)} from {_fmt(cat_change['previous_amount'], cur)} last month."
                    if cat_change and cat_change["delta"] > 0
                    else ""
                )
                budget_msg = (
                    f" You are currently {_fmt(abs(cat_budget['remaining']), cur)} over your {_fmt(cat_budget['limit'], cur)} budget."
                    if cat_budget and cat_budget["remaining"] < 0
                    else (f" You have {_fmt(cat_budget['remaining'], cur)} left in your {_fmt(cat_budget['limit'], cur)} budget." if cat_budget else "")
                )
                return (
                    f"You have spent {_fmt(cat_spend['amount'], cur)} on {context_cat} ({cat_spend['percentage']:.0f}% of your expenses).{trend_msg}{budget_msg}\n\n"
                    f"To bring {context_cat} down, try setting a realistic cap of {_fmt(target_cap, cur)} next month (saving {_fmt(cut, cur)}). "
                    f"Review your largest {context_cat} purchases and replace a few discretionary ones with lower-cost alternatives."
                )

            findings = self._build_problem_findings(shared, health_score, cur)
            steps = self._build_action_steps(shared, health_score, cur)
            top = sorted_cats[0] if sorted_cats else None
            lead = (
                f"You have spent {_fmt(m_exp, cur)} so far, with {top['category']} as your biggest expense ({_fmt(top['amount'], cur)})."
                if top
                else f"You have spent {_fmt(m_exp, cur)} so far."
            )
            why_block = "\n".join(f"- {f}" for f in findings[:2]) if findings else "- Focus on discretionary categories first so essential bills stay covered."
            how_block = "\n".join(f"{i + 1}. {s}" for i, s in enumerate(steps[:3]))
            return f"{lead}\n\nWhat is driving overspending:\n{why_block}\n\nPractical steps to control it:\n{how_block}"

        if intent == "save_more_advice":
            if m_inc <= 0:
                return "Record your monthly income first so I can calculate a realistic savings target for you. In the meantime, logging any amount you set aside in Budget -> Savings helps build the habit."
            target_20 = round(m_inc * 0.20, 2)
            non_ess = float(shared.get("spending_classes", {}).get("non_essential", 0.0))
            top = sorted_cats[0] if sorted_cats else None

            if sav_status != "Available":
                intro = (
                    f"You haven't recorded any actual savings this month yet (remaining balance of {_fmt(m_rem, cur)} is separate from savings). "
                    f"Aiming for 20% of your {_fmt(m_inc, cur)} income gives a target of {_fmt(target_20, cur)}."
                )
            elif sav_goal > 0 and actual_sav < sav_goal:
                gap = sav_goal - actual_sav
                intro = (
                    f"You have saved {_fmt(actual_sav, cur)} ({sav_rate:.1f}% of income) toward your {_fmt(sav_goal, cur)} goal, "
                    f"so you only need {_fmt(gap, cur)} more to hit it."
                )
            else:
                intro = (
                    f"You have saved {_fmt(actual_sav, cur)} this month ({sav_rate:.1f}% of your {_fmt(m_inc, cur)} income), "
                    f"with {_fmt(total_sav, cur)} accumulated overall."
                )

            tips = []
            if non_ess > 0:
                tips.append(f"Trim 15% from your non-essential spending ({_fmt(non_ess, cur)} total) to free up {_fmt(round(non_ess * 0.15, 2), cur)}.")
            elif top:
                tips.append(f"Look for a 10% cut ({_fmt(round(top['amount'] * 0.10, 2), cur)}) in {top['category']}, your highest expense category.")
            if m_rem > 0:
                suggested_transfer = round(min(m_rem * 0.5, max(20.0, target_20 - actual_sav)), 2) if actual_sav < target_20 else round(m_rem * 0.25, 2)
                if suggested_transfer > 0:
                    tips.append(f"Set aside {_fmt(suggested_transfer, cur)} right after payday in Budget -> Savings before discretionary spending.")
            if sav_goal <= 0:
                tips.append(f"Set a monthly savings goal (around {_fmt(target_20, cur)}) so you can track progress automatically.")

            tip_block = "\n".join(f"{i + 1}. {t}" for i, t in enumerate(tips[:3]))
            return f"{intro}\n\nHow to save more effectively:\n{tip_block}"

        if intent == "category_status" and context_cat:
            cat_spend = next((c for c in sorted_cats if c["category"].lower() == context_cat.lower()), None)
            cat_budget = next((b for b in budget_list if b["category"].lower() == context_cat.lower()), None)
            cat_change = next((c for c in shared["category_changes"] if c["category"].lower() == context_cat.lower()), None)

            parts = [f"{context_cat} Summary:"]
            if cat_spend:
                parts.append(f"- Spent: {_fmt(cat_spend['amount'], cur)} ({cat_spend['percentage']:.1f}% of expenses)")
            else:
                parts.append(f"- No {context_cat} expenses recorded yet in this period.")
            if cat_budget:
                if cat_budget["remaining"] >= 0:
                    parts.append(f"- Remaining Budget: {_fmt(cat_budget['remaining'], cur)} left out of {_fmt(cat_budget['limit'], cur)} ({cat_budget['usage_pct']:.0f}% used)")
                else:
                    parts.append(f"- Budget Status: Exceeded by {_fmt(abs(cat_budget['remaining']), cur)} ({_fmt(cat_budget['spent'], cur)} / {_fmt(cat_budget['limit'], cur)})")
            if cat_change:
                direction = "up" if cat_change["delta"] > 0 else "down"
                parts.append(f"- Month-over-Month: {direction} by {_fmt(abs(cat_change['delta']), cur)} ({cat_change['pct_change']:+.1f}%) vs last month")
            return "\n".join(parts)

        if intent == "comparison":
            if not shared["has_previous_month_transactions"]:
                return (
                    f"I only found transactions for the current period ({_fmt(m_exp, cur)} spent). "
                    f"Once you have transactions from at least two months, I can compare month-over-month changes."
                )
            prev_exp = float(shared["previous_month_expenses"])
            delta = float(shared["expense_delta"])
            delta_pct = float(shared["expense_delta_pct"])
            direction = "higher" if delta > 0 else ("lower" if delta < 0 else "the same")
            top_change = max(shared["category_changes"], key=lambda c: abs(c["delta"]), default=None)
            change_note = (
                f"\nThe biggest shift was in {top_change['category']} ({top_change['pct_change']:+.1f}%, {_fmt(abs(top_change['delta']), cur)})."
                if top_change
                else ""
            )
            return (
                f"This month ({shared['current_month']}) you spent {_fmt(m_exp, cur)}, compared with {_fmt(prev_exp, cur)} last month ({shared['previous_month']}). "
                f"That is {_fmt(abs(delta), cur)} {direction} ({delta_pct:+.1f}%).{change_note}"
            )

        if intent == "top_spending":
            if not sorted_cats:
                return "You have no expense transactions recorded yet, so there is no top spending category to report."
            top = sorted_cats[0]
            second = sorted_cats[1] if len(sorted_cats) > 1 else None
            second_text = f", followed by {second['category']} at {_fmt(second['amount'], cur)}" if second else ""
            change_obj = next((c for c in shared["category_changes"] if c["category"] == top["category"]), None)
            trend_note = (
                f" That is {_fmt(change_obj['delta'], cur)} higher than last month ({_fmt(change_obj['previous_amount'], cur)})."
                if change_obj and change_obj["delta"] > 0
                else ""
            )
            cut_suggestion = round(max(10.0, top["amount"] * 0.10), 2)
            return (
                f"Your expenses are {_fmt(m_exp, cur)}. {top['category']} is your highest spending category "
                f"at {_fmt(top['amount'], cur)} ({top['percentage']:.1f}% of expenses){second_text}.{trend_note}\n"
                f"Trimming 10% ({_fmt(cut_suggestion, cur)}) from {top['category']} would keep more money in your remaining balance."
            )

        if intent == "affordability":
            numbers = re.findall(r"(?:RM|\$)?\s*(\d+(?:\.\d{1,2})?)", message)
            if not numbers:
                return f"To check affordability, include an amount (for example: Can I afford {cur}150?)."
            target_amt = float(numbers[0])
            if m_inc <= 0:
                return "I cannot verify affordability because no monthly income is recorded yet."
            remaining_safe = max(0.0, m_inc - pred_total)
            if target_amt <= remaining_safe * 0.4:
                return f"Yes, {_fmt(target_amt, cur)} fits comfortably within your projected remaining buffer of {_fmt(remaining_safe, cur)}."
            if target_amt <= remaining_safe:
                return f"You can cover {_fmt(target_amt, cur)}, though it uses {((target_amt / remaining_safe) * 100):.0f}% of your remaining projected buffer ({_fmt(remaining_safe, cur)})."
            return f"Spending {_fmt(target_amt, cur)} is risky right now because it exceeds your projected remaining buffer ({_fmt(remaining_safe, cur)}) and could push expenses above income."

        if intent == "forecast":
            return (
                f"Based on your current spending of {_fmt(m_exp, cur)} ({_fmt(float(forecast.get('daily_velocity', 0.0)), cur)}/day), "
                f"your projected month-end spend is {_fmt(pred_total, cur)}, leaving an estimated remaining balance of {_fmt(m_inc - pred_total, cur)}."
            )

        if intent == "budget_status":
            if not budget_list:
                return "You have not set any category budgets yet. Open the Budget tab to add category limits."
            lines = []
            for b in budget_list:
                tag = "Exceeded" if b["spent"] > b["limit"] else ("Near limit" if b["usage_pct"] >= 80 else "Within limit")
                lines.append(f"- {b['category']}: {_fmt(b['spent'], cur)} / {_fmt(b['limit'], cur)} ({b['usage_pct']:.0f}% - {tag})")
            status_head = (
                f"You have exceeded {len(exceeded)} budget(s)."
                if exceeded
                else "All your budgets are currently within their limits."
            )
            return f"{status_head}\n" + "\n".join(lines)

        if intent == "savings_status":
            sav_line = (
                f"You have saved {_fmt(actual_sav, cur)} this month ({sav_rate:.1f}% of monthly income)"
                if has_sav
                else "You have not recorded any actual savings this month yet"
            )
            if sav_goal > 0:
                gap = max(0.0, sav_goal - actual_sav)
                goal_line = (
                    f" toward your {_fmt(sav_goal, cur)} monthly goal ({goal_pct:.1f}% reached — "
                    + (f"{_fmt(gap, cur)} more needed)." if gap > 0 else "goal reached!).")
                )
            else:
                goal_line = ". You can set a monthly goal in Budget -> Savings."
            return (
                f"{sav_line}{goal_line}\n"
                f"Total accumulated savings: {_fmt(total_sav, cur)}. Remaining balance (Income - Expenses): {_fmt(m_rem, cur)}."
            )

        if intent == "health_score_info":
            sav_score = health_score.get("savings_behaviour_score")
            sav_disp = f"{sav_score}/100 ({sav_rate:.1f}% rate)" if sav_score is not None else "Unavailable (no actual savings logged)"
            return (
                f"Your Financial Health Score is {health_score.get('score')}/100 ({health_score.get('rating')}).\n"
                f"- Savings Behaviour: {sav_disp}\n"
                f"- Budget Control: {health_score.get('breakdown', {}).get('budget_control')}/35\n"
                f"- Expense Ratio: {health_score.get('breakdown', {}).get('expense_ratio')}/25\n\n"
                f"Ask 'How can I improve my financial health next month?' if you would like a personalized action plan."
            )

        if intent == "spending_overview":
            top_line = f" Your top spending category is {sorted_cats[0]['category']} ({_fmt(sorted_cats[0]['amount'], cur)})." if sorted_cats else ""
            return (
                f"So far you have {_fmt(m_inc, cur)} in income, {_fmt(m_exp, cur)} in expenses, "
                f"and a remaining balance of {_fmt(m_rem, cur)}. Actual monthly savings: {_fmt(actual_sav, cur)} ({sav_status}).{top_line}"
            )

        return (
            "I can help you understand your spending and plan improvements. Try asking:\n"
            "- How can I improve my financial health next month?\n"
            "- What are the biggest problems with my spending habits?\n"
            "- How can I save more money?\n"
            "- How can I reduce my food expenses?"
        )


advisor_agent = FinancialAdvisorAgent()
