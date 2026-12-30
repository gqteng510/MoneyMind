"""
MoneyMind Backend Service
FastAPI REST API supporting Native Android (Kotlin) & Web clients.
Includes:
- Authentication (Register/Login)
- Transactions Management
- Budget Management
- Machine Learning Spending Forecasts (Scikit-Learn, Pandas, NumPy)
- IsolationForest Anomaly Detection
- Context-Aware AI Financial Assistant
- Financial Statement & Executive Report Generation
"""

from fastapi import FastAPI, HTTPException, Header, Depends
from fastapi.middleware.cors import CORSMiddleware
import anyio
from pydantic import BaseModel, Field
from typing import Optional, List, Dict, Any
from datetime import datetime
import base64

from ml_engine import ml_engine
from financial_advisor import advisor_agent
from financial_analysis import analyze_user_finances
from report_generator import report_generator
from firebase_service import firebase_service
from email_service import email_service

app = FastAPI(
    title="MoneyMind AI Financial Service",
    description="AI-powered personal finance management API using FastAPI, Scikit-learn, Pandas, NumPy, and Firebase.",
    version="1.0.0"
)

# Enable CORS for Mobile Emulators, Localhost, Laragon
app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)


# ==========================================
# Pydantic Request/Response Models
# ==========================================
class RegisterRequest(BaseModel):
    name: str = Field(..., example="Alex Johnson")
    email: str = Field(..., example="alex@moneymind.com")
    password: str = Field(..., min_length=6, example="password123")


class LoginRequest(BaseModel):
    email: str = Field(..., example="demo@moneymind.com")
    password: str = Field(..., example="password123")


class TransactionCreateRequest(BaseModel):
    title: str = Field(..., example="Grocery Shopping")
    amount: float = Field(..., gt=0, example=85.50)
    type: str = Field(..., example="expense")  # 'expense' or 'income'
    category: str = Field(..., example="Food & Dining")
    date: Optional[str] = Field(default_factory=lambda: datetime.now().strftime("%Y-%m-%d"))


class BudgetUpsertRequest(BaseModel):
    category: str = Field(..., example="Food & Dining")
    limit: float = Field(..., gt=0, example=500.0)
    color: Optional[str] = "#4D96FF"


class SavingsRecordRequest(BaseModel):
    title: str = Field(..., example="Emergency Fund")
    amount: float = Field(..., gt=0, example=500.0)
    date: Optional[str] = Field(default_factory=lambda: datetime.now().strftime("%Y-%m-%d"))


class SavingsGoalRequest(BaseModel):
    monthly_savings_goal: float = Field(..., ge=0, example=600.0)


class ChatQueryRequest(BaseModel):
    message: str = Field(..., example="Can I afford a $150 dinner tonight?")
    history: List[Dict[str, str]] = Field(default_factory=list)
    currency_symbol: str = Field(default="RM", example="RM")


class FcmNotificationRequest(BaseModel):
    email: Optional[str] = Field(default=None, example="demo@moneymind.com")
    topic: Optional[str] = Field(default=None, example="moneymind_alerts")
    title: str = Field(..., example="Budget Warning: Food & Dining")
    body: str = Field(..., example="You have reached 85% of your Food & Dining monthly budget.")
    alert_type: str = Field(default="spending_alert", example="spending_alert")


class EmailNotificationRequest(BaseModel):
    email: str = Field(..., example="demo@moneymind.com")
    title: str = Field(..., example="Budget Warning: Food & Dining")
    body: str = Field(..., example="You have reached 85% of your Food & Dining monthly budget.")
    alert_type: str = Field(default="spending_alert", example="spending_alert")
    pdf_base64: Optional[str] = None
    pdf_filename: Optional[str] = None


async def verify_user_access(
    email: str = "demo@moneymind.com",
    authorization: Optional[str] = Header(default=None),
) -> str:
    clean_email = (email or "").strip().lower()
    if not authorization or not authorization.lower().startswith("bearer "):
        raise HTTPException(status_code=401, detail="Missing Firebase authorization token")
    token = authorization.split(" ", 1)[1].strip()
    verified_email, email_verified = await anyio.to_thread.run_sync(
        firebase_service.verify_id_token_with_status, token
    )
    if not verified_email:
        raise HTTPException(status_code=401, detail="Invalid or expired Firebase authorization token")
    if not email_verified:
        raise HTTPException(
            status_code=403,
            detail="Email address is not verified. Please verify your email before accessing MoneyMind."
        )
    if verified_email != clean_email:
        raise HTTPException(status_code=403, detail="Access denied: email does not match authenticated user")
    firebase_service.set_request_id_token(token)
    return verified_email


# ==========================================
# Authentication Endpoints
# ==========================================
@app.get("/")
def health_check():
    return {
        "status": "online",
        "service": "MoneyMind AI Financial Microservice",
        "ml_engine_ready": ml_engine.ml_ready,
        "firebase_active": firebase_service.firebase_active,
        "timestamp": datetime.now().isoformat()
    }


@app.post("/api/auth/register")
def register(req: RegisterRequest):
    res = firebase_service.verify_or_create_user(req.email, req.password, req.name)
    if "error" in res:
        raise HTTPException(status_code=400, detail=res["error"])
    return {
        "message": "User registered successfully",
        "user": {
            "uid": res["uid"],
            "name": res["name"],
            "email": res["email"],
            "total_income": res["total_income"]
        }
    }


@app.post("/api/auth/login")
def login(req: LoginRequest):
    user = firebase_service.authenticate_user(req.email, req.password)
    if not user:
        raise HTTPException(status_code=401, detail="Invalid email or password")
    return {
        "message": "Login successful",
        "user": user,
        "token": f"bearer_{user['uid']}"
    }


# ==========================================
# Dashboard & Profile Summary
# ==========================================
def _build_savings_summary(email: str, txs: List[Dict[str, Any]]) -> Dict[str, Any]:
    current_month = datetime.now().strftime("%Y-%m")
    savings_records = firebase_service.get_user_savings(email)
    monthly_records = [s for s in savings_records if str(s.get("date", "")).startswith(current_month)]
    actual_monthly_savings = sum(float(s.get("amount", 0.0)) for s in monthly_records)
    total_accumulated_savings = sum(float(s.get("amount", 0.0)) for s in savings_records)
    monthly_income = sum(
        float(t.get("amount", 0.0))
        for t in txs
        if t.get("type", "").lower() == "income" and str(t.get("date", "")).startswith(current_month)
    )
    monthly_goal = firebase_service.get_monthly_savings_goal(email)
    goal_progress_pct = round((actual_monthly_savings / monthly_goal) * 100.0, 1) if monthly_goal > 0 else 0.0
    return {
        "records": savings_records,
        "has_savings_records": len(monthly_records) > 0,
        "actual_monthly_savings": round(actual_monthly_savings, 2),
        "total_accumulated_savings": round(total_accumulated_savings, 2),
        "monthly_savings_goal": round(monthly_goal, 2),
        "goal_progress_pct": goal_progress_pct,
        "monthly_income": round(monthly_income, 2),
    }


@app.get("/api/dashboard/summary")
def get_dashboard_summary(email: str = Depends(verify_user_access)):
    txs = firebase_service.get_user_transactions(email)
    budgets = firebase_service.get_user_budgets(email)
    sav = _build_savings_summary(email, txs)

    cur_month = datetime.now().strftime("%Y-%m")
    all_time_income = sum(float(t["amount"]) for t in txs if t.get("type") == "income")
    all_time_expenses = sum(float(t["amount"]) for t in txs if t.get("type") == "expense")
    total_balance = all_time_income - all_time_expenses
    total_income = sum(
        float(t["amount"])
        for t in txs
        if t.get("type") == "income" and str(t.get("date", "")).startswith(cur_month)
    )
    total_expenses = sum(
        float(t["amount"])
        for t in txs
        if t.get("type") == "expense" and str(t.get("date", "")).startswith(cur_month)
    )

    forecast = ml_engine.predict_month_end_spending(txs)
    anomalies = ml_engine.detect_anomalies(txs)
    health = ml_engine.calculate_financial_health_score(
        total_income,
        total_expenses,
        budgets,
        actual_monthly_savings=sav["actual_monthly_savings"],
        monthly_income=sav["monthly_income"],
        has_savings_records=sav["has_savings_records"],
    )
    insights = advisor_agent.generate_proactive_insights(
        "User", total_income, total_expenses, txs, budgets, forecast, anomalies, savings_summary=sav
    )

    return {
        "user_email": email,
        "total_balance": round(total_balance, 2),
        "total_income": round(total_income, 2),
        "total_expenses": round(total_expenses, 2),
        "actual_monthly_savings": sav["actual_monthly_savings"],
        "total_accumulated_savings": sav["total_accumulated_savings"],
        "monthly_savings_goal": sav["monthly_savings_goal"],
        "savings_goal_progress_pct": sav["goal_progress_pct"],
        "has_savings_records": sav["has_savings_records"],
        "savings_records": sav["records"],
        "forecast": forecast,
        "anomalies_count": len(anomalies),
        "health_score": health,
        "recent_transactions": txs[:5],
        "budgets": budgets,
        "proactive_insights": insights[:3]
    }


# ==========================================
# Transactions Management
# ==========================================
@app.get("/api/transactions")
def get_transactions(email: str = Depends(verify_user_access)):
    return {"transactions": firebase_service.get_user_transactions(email)}


@app.post("/api/transactions")
def add_transaction(req: TransactionCreateRequest, email: str = Depends(verify_user_access)):
    tx = firebase_service.add_transaction(
        email, req.title, req.amount, req.type, req.category, req.date
    )
    alert_result = None
    if req.type.lower() == "expense":
        budgets = firebase_service.get_user_budgets(email)
        for b in budgets:
            if b.get("category", "").lower() == req.category.lower() and float(b.get("limit", 0)) > 0:
                limit = float(b["limit"])
                spent = float(b.get("spent", 0))
                pct = (spent / limit) * 100
                if spent > limit:
                    alert_title = f"Budget Exceeded: {b['category']}"
                    alert_body = f"You have spent ${spent:.2f} of your ${limit:.2f} {b['category']} budget ({int(pct)}%)."
                    alert_result = {
                        "push": firebase_service.send_fcm_notification(
                            title=alert_title,
                            body=alert_body,
                            user_email=email,
                            alert_type="budget_exceeded",
                        ),
                        "email": email_service.send_email(
                            to_email=email,
                            title=alert_title,
                            body=alert_body,
                            alert_type="budget_exceeded",
                        ),
                    }
                elif pct >= 80:
                    alert_title = f"Budget Warning: {b['category']}"
                    alert_body = f"You have used {int(pct)}% (${spent:.2f} / ${limit:.2f}) of your {b['category']} budget."
                    alert_result = {
                        "push": firebase_service.send_fcm_notification(
                            title=alert_title,
                            body=alert_body,
                            user_email=email,
                            alert_type="budget_warning",
                        ),
                        "email": email_service.send_email(
                            to_email=email,
                            title=alert_title,
                            body=alert_body,
                            alert_type="budget_warning",
                        ),
                    }
                break
    return {"message": "Transaction recorded", "transaction": tx, "alert_push": alert_result}


@app.delete("/api/transactions/{tx_id}")
def delete_transaction(tx_id: str, email: str = Depends(verify_user_access)):
    success = firebase_service.delete_transaction(email, tx_id)
    if not success:
        raise HTTPException(status_code=404, detail="Transaction not found")
    return {"message": "Transaction removed successfully"}


# ==========================================
# Budget Management
# ==========================================
@app.get("/api/budgets")
def get_budgets(email: str = Depends(verify_user_access)):
    return {"budgets": firebase_service.get_user_budgets(email)}


@app.post("/api/budgets")
def set_budget(req: BudgetUpsertRequest, email: str = Depends(verify_user_access)):
    budget = firebase_service.update_or_create_budget(
        email, req.category, req.limit, req.color
    )
    return {"message": "Budget saved", "budget": budget}


# ==========================================
# Savings Management
# ==========================================
@app.get("/api/savings")
def get_savings(email: str = Depends(verify_user_access)):
    txs = firebase_service.get_user_transactions(email)
    return _build_savings_summary(email, txs)


@app.post("/api/savings")
def add_savings(req: SavingsRecordRequest, email: str = Depends(verify_user_access)):
    record = firebase_service.add_savings_record(
        email, req.title, req.amount, req.date or datetime.now().strftime("%Y-%m-%d")
    )
    return {"message": "Savings record added", "record": record}


@app.put("/api/savings/{savings_id}")
def update_savings(savings_id: str, req: SavingsRecordRequest, email: str = Depends(verify_user_access)):
    updated = firebase_service.update_savings_record(
        email, savings_id, req.title, req.amount, req.date or datetime.now().strftime("%Y-%m-%d")
    )
    if not updated:
        raise HTTPException(status_code=404, detail="Savings record not found or access denied")
    return {"message": "Savings record updated", "record": updated}


@app.delete("/api/savings/{savings_id}")
def delete_savings(savings_id: str, email: str = Depends(verify_user_access)):
    success = firebase_service.delete_savings_record(email, savings_id)
    if not success:
        raise HTTPException(status_code=404, detail="Savings record not found or access denied")
    return {"message": "Savings record deleted"}


@app.get("/api/savings/goal")
def get_savings_goal(email: str = Depends(verify_user_access)):
    return {"monthly_savings_goal": firebase_service.get_monthly_savings_goal(email)}


@app.post("/api/savings/goal")
def set_savings_goal(req: SavingsGoalRequest, email: str = Depends(verify_user_access)):
    goal = firebase_service.set_monthly_savings_goal(email, req.monthly_savings_goal)
    return {"message": "Monthly savings goal saved", "monthly_savings_goal": goal}


# ==========================================
# Machine Learning & AI Insights
# ==========================================
@app.get("/api/ai/forecast")
def get_spending_forecast(email: str = Depends(verify_user_access)):
    txs = firebase_service.get_user_transactions(email)
    forecast = ml_engine.predict_month_end_spending(txs)
    return forecast


@app.get("/api/ai/anomalies")
def get_anomalies(currency_symbol: str = "RM", email: str = Depends(verify_user_access)):
    txs = firebase_service.get_user_transactions(email)
    anomalies = ml_engine.detect_anomalies(txs, currency_symbol=currency_symbol)
    return {"anomalies": anomalies}


@app.get("/api/ai/insights")
def get_ai_insights(currency_symbol: str = "RM", email: str = Depends(verify_user_access)):
    txs = firebase_service.get_user_transactions(email)
    budgets = firebase_service.get_user_budgets(email)
    sav = _build_savings_summary(email, txs)
    total_income = sum(float(t["amount"]) for t in txs if t.get("type") == "income")
    total_expenses = sum(float(t["amount"]) for t in txs if t.get("type") == "expense")
    
    forecast = ml_engine.predict_month_end_spending(txs)
    anomalies = ml_engine.detect_anomalies(txs, currency_symbol=currency_symbol)
    health = ml_engine.calculate_financial_health_score(
        total_income,
        total_expenses,
        budgets,
        actual_monthly_savings=sav["actual_monthly_savings"],
        monthly_income=sav["monthly_income"],
        has_savings_records=sav["has_savings_records"],
    )
    analysis = analyze_user_finances(
        transactions=txs,
        budgets=budgets,
        savings_summary=sav,
        forecast=forecast,
        anomalies=anomalies,
        health_score=health,
        currency_symbol=currency_symbol,
    )
    insights = advisor_agent.generate_recommendations_from_analysis(analysis)
    return {
        "insights": insights,
        "health_score": health,
        "anomalies": anomalies,
        "forecast": forecast,
        "savings": sav,
        "analysis": analysis,
    }


@app.post("/api/ai/chat")
def chat_with_advisor(req: ChatQueryRequest, user_name: str = "Alex", email: str = Depends(verify_user_access)):
    txs = firebase_service.get_user_transactions(email)
    budgets = firebase_service.get_user_budgets(email)
    sav = _build_savings_summary(email, txs)
    total_income = sum(float(t["amount"]) for t in txs if t.get("type") == "income")
    total_expenses = sum(float(t["amount"]) for t in txs if t.get("type") == "expense")
    
    forecast = ml_engine.predict_month_end_spending(txs)
    anomalies = ml_engine.detect_anomalies(txs, currency_symbol=req.currency_symbol)
    health = ml_engine.calculate_financial_health_score(
        total_income,
        total_expenses,
        budgets,
        actual_monthly_savings=sav["actual_monthly_savings"],
        monthly_income=sav["monthly_income"],
        has_savings_records=sav["has_savings_records"],
    )
    analysis = analyze_user_finances(
        transactions=txs,
        budgets=budgets,
        savings_summary=sav,
        forecast=forecast,
        anomalies=anomalies,
        health_score=health,
        currency_symbol=req.currency_symbol,
    )
    
    reply = advisor_agent.answer_query(
        user_name=user_name,
        message=req.message,
        income=total_income,
        expenses=total_expenses,
        transactions=txs,
        budgets=budgets,
        forecast=forecast,
        health_score=health,
        savings_summary=sav,
        history=req.history,
        currency_symbol=req.currency_symbol,
        analysis=analysis,
    )
    return {
        "user_query": req.message,
        "ai_response": reply,
        "timestamp": datetime.now().isoformat()
    }


# ==========================================
# Report Generation
# ==========================================
@app.post("/api/reports/generate")
def generate_report(user_name: str = "Alex Johnson", email: str = Depends(verify_user_access)):
    txs = firebase_service.get_user_transactions(email)
    budgets = firebase_service.get_user_budgets(email)
    sav = _build_savings_summary(email, txs)
    total_income = sum(float(t["amount"]) for t in txs if t.get("type") == "income")
    total_expenses = sum(float(t["amount"]) for t in txs if t.get("type") == "expense")
    
    health = ml_engine.calculate_financial_health_score(
        total_income,
        total_expenses,
        budgets,
        actual_monthly_savings=sav["actual_monthly_savings"],
        monthly_income=sav["monthly_income"],
        has_savings_records=sav["has_savings_records"],
    )
    forecast = ml_engine.predict_month_end_spending(txs)
    
    report = report_generator.generate_report(
        user_name=user_name,
        income=total_income,
        expenses=total_expenses,
        transactions=txs,
        budgets=budgets,
        health_score=health,
        forecast=forecast,
        savings_summary=sav,
    )
    return {"report": report}


# ==========================================
# Firebase Cloud Messaging (Push Alerts)
# ==========================================
@app.post("/api/notifications/send")
def send_notification(req: FcmNotificationRequest):
    push_res = firebase_service.send_fcm_notification(
        title=req.title,
        body=req.body,
        user_email=req.email,
        alert_type=req.alert_type,
        topic=None if req.email else req.topic,
    )
    email_res = (
        email_service.send_email(
            to_email=req.email,
            title=req.title,
            body=req.body,
            alert_type=req.alert_type,
        )
        if req.email
        else {"sent": False, "reason": "No recipient email provided"}
    )
    return {"push": push_res, "email": email_res}


@app.post("/api/notifications/email")
def send_email_notification(req: EmailNotificationRequest):
    pdf_bytes = None
    if req.pdf_base64:
        try:
            pdf_bytes = base64.b64decode(req.pdf_base64)
        except Exception:
            pdf_bytes = None
    return email_service.send_email(
        to_email=req.email,
        title=req.title,
        body=req.body,
        alert_type=req.alert_type,
        attachment_bytes=pdf_bytes,
        attachment_filename=req.pdf_filename,
    )


if __name__ == "__main__":
    import os
    import uvicorn
    port = int(os.environ.get("PORT", "8080"))
    uvicorn.run("main:app", host="0.0.0.0", port=port)
