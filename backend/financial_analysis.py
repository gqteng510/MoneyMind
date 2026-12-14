"""
MoneyMind Shared Financial Analysis Service
Single source of truth used by both AI Recommendations and the AI Assistant
so both features produce consistent figures, behaviour detections, and explanations.
"""

from datetime import datetime
from typing import Any, Dict, List, Optional


DEFAULT_CATEGORY_CLASSIFICATION: Dict[str, str] = {
    "housing": "essential",
    "bills & utilities": "essential",
    "food & dining": "essential",
    "transportation": "essential",
    "shopping": "non_essential",
    "entertainment": "non_essential",
}


def classify_category(
    category: str,
    classification_map: Optional[Dict[str, str]] = None,
) -> str:
    """
    Classify a category as 'essential', 'non_essential', or 'unclassified'.
    Never forces unknown or ambiguous categories into essential/non_essential.
    """
    mapping = classification_map if classification_map is not None else DEFAULT_CATEGORY_CLASSIFICATION
    key = (category or "").strip().lower()
    if not key:
        return "unclassified"
    return mapping.get(key, "unclassified")


def _previous_month_prefix(now: datetime) -> str:
    year = now.year
    month = now.month - 1
    if month == 0:
        month = 12
        year -= 1
    return f"{year:04d}-{month:02d}"


def analyze_user_finances(
    transactions: List[Dict[str, Any]],
    budgets: List[Dict[str, Any]],
    savings_summary: Dict[str, Any],
    forecast: Dict[str, Any],
    anomalies: List[Dict[str, Any]],
    health_score: Dict[str, Any],
    currency_symbol: str = "RM",
    category_classification: Optional[Dict[str, str]] = None,
    reference_date: Optional[datetime] = None,
) -> Dict[str, Any]:
    """
    Compute a unified, consistent financial snapshot across:
    - Current month vs previous month income, expenses, remaining balance
    - Category spending breakdown & month-over-month deltas
    - Configurable essential / non_essential / unclassified totals
    - Actual savings, monthly goal, and remaining balance (kept strictly separate)
    - Budget limits, usage, and remaining amounts
    - Detected behaviours with supporting data
    """
    now = reference_date or datetime.now()
    cur_month = now.strftime("%Y-%m")
    prev_month = _previous_month_prefix(now)

    cur_txs = [t for t in transactions if str(t.get("date", "")).startswith(cur_month)]
    prev_txs = [t for t in transactions if str(t.get("date", "")).startswith(prev_month)]

    # Overall totals across all records
    total_income = sum(float(t.get("amount", 0.0)) for t in transactions if str(t.get("type", "")).lower() == "income")
    total_expenses = sum(float(t.get("amount", 0.0)) for t in transactions if str(t.get("type", "")).lower() == "expense")
    total_remaining_balance = total_income - total_expenses

    # Current month & previous month totals
    cur_income = sum(float(t.get("amount", 0.0)) for t in cur_txs if str(t.get("type", "")).lower() == "income")
    cur_expenses = sum(float(t.get("amount", 0.0)) for t in cur_txs if str(t.get("type", "")).lower() == "expense")
    cur_remaining_balance = cur_income - cur_expenses

    prev_income = sum(float(t.get("amount", 0.0)) for t in prev_txs if str(t.get("type", "")).lower() == "income")
    prev_expenses = sum(float(t.get("amount", 0.0)) for t in prev_txs if str(t.get("type", "")).lower() == "expense")

    # Category totals (current month, previous month, and all-time fallback)
    cur_cat_totals: Dict[str, float] = {}
    prev_cat_totals: Dict[str, float] = {}
    all_cat_totals: Dict[str, float] = {}

    for t in transactions:
        if str(t.get("type", "")).lower() != "expense":
            continue
        amt = float(t.get("amount", 0.0))
        if amt <= 0:
            continue
        cat = str(t.get("category") or "General").strip() or "General"
        date_str = str(t.get("date", ""))
        all_cat_totals[cat] = all_cat_totals.get(cat, 0.0) + amt
        if date_str.startswith(cur_month):
            cur_cat_totals[cat] = cur_cat_totals.get(cat, 0.0) + amt
        elif date_str.startswith(prev_month):
            prev_cat_totals[cat] = prev_cat_totals.get(cat, 0.0) + amt

    active_cat_totals = cur_cat_totals if cur_cat_totals else all_cat_totals
    active_expenses = cur_expenses if cur_txs else total_expenses
    active_income = cur_income if cur_income > 0 else total_income
    active_remaining = active_income - active_expenses

    sorted_categories = sorted(active_cat_totals.items(), key=lambda kv: kv[1], reverse=True)

    # Essential vs non-essential vs unclassified (never forces unknown categories)
    spending_classes = {"essential": 0.0, "non_essential": 0.0, "unclassified": 0.0}
    for cat, amt in active_cat_totals.items():
        cls = classify_category(cat, category_classification)
        spending_classes[cls] = spending_classes.get(cls, 0.0) + amt

    # Category month-over-month changes (only when previous month has data)
    category_changes: List[Dict[str, Any]] = []
    for cat, cur_amt in sorted_categories:
        prev_amt = prev_cat_totals.get(cat, 0.0)
        if prev_amt > 0:
            delta = cur_amt - prev_amt
            pct_change = (delta / prev_amt) * 100.0
            category_changes.append({
                "category": cat,
                "current_amount": round(cur_amt, 2),
                "previous_amount": round(prev_amt, 2),
                "delta": round(delta, 2),
                "pct_change": round(pct_change, 1),
            })

    # Budget analysis
    budget_details: List[Dict[str, Any]] = []
    exceeded_budgets: List[Dict[str, Any]] = []
    approaching_budgets: List[Dict[str, Any]] = []
    for b in budgets:
        cat = str(b.get("category", "")).strip()
        limit = float(b.get("limit", 0.0))
        # Prefer active month expense for that category when current-month txs exist, else stored/all spent
        spent = cur_cat_totals.get(cat, 0.0) if cur_txs else float(b.get("spent", all_cat_totals.get(cat, 0.0)))
        if limit > 0:
            pct = (spent / limit) * 100.0
            remaining = limit - spent
            entry = {
                "category": cat,
                "limit": round(limit, 2),
                "spent": round(spent, 2),
                "remaining": round(remaining, 2),
                "usage_pct": round(pct, 1),
            }
            budget_details.append(entry)
            if spent > limit:
                exceeded_budgets.append(entry)
            elif pct >= 80.0:
                approaching_budgets.append(entry)

    # Actual savings (never replaced with remaining balance)
    actual_monthly_savings = float(savings_summary.get("actual_monthly_savings", 0.0))
    total_accumulated_savings = float(savings_summary.get("total_accumulated_savings", 0.0))
    monthly_savings_goal = float(savings_summary.get("monthly_savings_goal", 0.0))
    goal_progress_pct = float(savings_summary.get("goal_progress_pct", 0.0))
    has_savings_records = bool(savings_summary.get("has_savings_records", False))

    # Month-over-month expense trend
    expense_delta = (cur_expenses - prev_expenses) if (prev_expenses > 0 and cur_txs) else 0.0
    expense_delta_pct = ((expense_delta / prev_expenses) * 100.0) if (prev_expenses > 0 and cur_txs) else 0.0

    # Behaviour flags (only raised with real supporting data)
    behaviours: List[str] = []
    if active_income > 0 and active_expenses > active_income:
        behaviours.append("overspending")
    if exceeded_budgets:
        behaviours.append("budget_exceeded")
    if sorted_categories and active_expenses > 0:
        top_cat, top_amt = sorted_categories[0]
        if (top_amt / active_expenses) >= 0.45 and len(sorted_categories) >= 2:
            behaviours.append("high_category_spending")
    if prev_expenses > 0 and cur_txs and expense_delta_pct >= 15.0:
        behaviours.append("increasing_expenses")
    if any(ch["pct_change"] >= 25.0 and ch["delta"] >= 20.0 for ch in category_changes):
        behaviours.append("unusual_spending")
    if (
        (monthly_savings_goal > 0 and actual_monthly_savings < monthly_savings_goal)
        or (has_savings_records and active_income > 0 and float(health_score.get("savings_rate_pct", 0.0)) < 10.0)
    ):
        behaviours.append("poor_savings_habit")
    if (
        active_income > 0
        and active_expenses <= active_income
        and not exceeded_budgets
        and has_savings_records
        and float(health_score.get("savings_rate_pct", 0.0)) >= 20.0
    ):
        behaviours.append("healthy_financial_behaviour")

    return {
        "currency_symbol": currency_symbol,
        "current_month": cur_month,
        "previous_month": prev_month,
        "has_transactions": len(transactions) > 0,
        "has_current_month_transactions": len(cur_txs) > 0,
        "has_previous_month_transactions": len(prev_txs) > 0,
        "total_income": round(total_income, 2),
        "total_expenses": round(total_expenses, 2),
        "total_remaining_balance": round(total_remaining_balance, 2),
        "monthly_income": round(active_income, 2),
        "monthly_expenses": round(active_expenses, 2),
        "monthly_remaining_balance": round(active_remaining, 2),
        "previous_month_income": round(prev_income, 2),
        "previous_month_expenses": round(prev_expenses, 2),
        "expense_delta": round(expense_delta, 2),
        "expense_delta_pct": round(expense_delta_pct, 1),
        "sorted_categories": [
            {
                "category": c,
                "amount": round(a, 2),
                "percentage": round((a / active_expenses) * 100.0, 1) if active_expenses > 0 else 0.0,
                "classification": classify_category(c, category_classification),
            }
            for c, a in sorted_categories
        ],
        "spending_classes": {k: round(v, 2) for k, v in spending_classes.items()},
        "category_changes": category_changes,
        "budgets": budget_details,
        "exceeded_budgets": exceeded_budgets,
        "approaching_budgets": approaching_budgets,
        "actual_monthly_savings": round(actual_monthly_savings, 2),
        "total_accumulated_savings": round(total_accumulated_savings, 2),
        "monthly_savings_goal": round(monthly_savings_goal, 2),
        "goal_progress_pct": round(goal_progress_pct, 1),
        "has_savings_records": has_savings_records,
        "forecast": forecast,
        "anomalies": anomalies,
        "health_score": health_score,
        "behaviours": behaviours,
        "recent_transactions": transactions[:10],
    }
