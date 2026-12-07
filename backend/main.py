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
from pydantic import BaseModel, Field
from typing import Optional, List, Dict, Any
from datetime import datetime
import base64

from ml_engine import ml_engine
from financial_advisor import advisor_agent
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


class ChatQueryRequest(BaseModel):
    message: str = Field(..., example="Can I afford a $150 dinner tonight?")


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
@app.get("/api/dashboard/summary")
def get_dashboard_summary(email: str = "demo@moneymind.com"):
    txs = firebase_service.get_user_transactions(email)
    budgets = firebase_service.get_user_budgets(email)

    total_income = sum(float(t["amount"]) for t in txs if t.get("type") == "income")
    total_expenses = sum(float(t["amount"]) for t in txs if t.get("type") == "expense")
    total_balance = total_income - total_expenses

    forecast = ml_engine.predict_month_end_spending(txs)
    anomalies = ml_engine.detect_anomalies(txs)
    health = ml_engine.calculate_financial_health_score(total_income, total_expenses, budgets)
    insights = advisor_agent.generate_proactive_insights(
        "User", total_income, total_expenses, txs, budgets, forecast, anomalies
    )

    return {
        "user_email": email,
        "total_balance": round(total_balance, 2),
        "total_income": round(total_income, 2),
        "total_expenses": round(total_expenses, 2),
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
def get_transactions(email: str = "demo@moneymind.com"):
    return {"transactions": firebase_service.get_user_transactions(email)}


@app.post("/api/transactions")
def add_transaction(req: TransactionCreateRequest, email: str = "demo@moneymind.com"):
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
def delete_transaction(tx_id: str, email: str = "demo@moneymind.com"):
    success = firebase_service.delete_transaction(email, tx_id)
    if not success:
        raise HTTPException(status_code=404, detail="Transaction not found")
    return {"message": "Transaction removed successfully"}


# ==========================================
# Budget Management
# ==========================================
@app.get("/api/budgets")
def get_budgets(email: str = "demo@moneymind.com"):
    return {"budgets": firebase_service.get_user_budgets(email)}


@app.post("/api/budgets")
def set_budget(req: BudgetUpsertRequest, email: str = "demo@moneymind.com"):
    budget = firebase_service.update_or_create_budget(
        email, req.category, req.limit, req.color
    )
    return {"message": "Budget saved", "budget": budget}


# ==========================================
# Machine Learning & AI Insights
# ==========================================
@app.get("/api/ai/forecast")
def get_spending_forecast(email: str = "demo@moneymind.com"):
    txs = firebase_service.get_user_transactions(email)
    forecast = ml_engine.predict_month_end_spending(txs)
    return forecast


@app.get("/api/ai/anomalies")
def get_anomalies(email: str = "demo@moneymind.com"):
    txs = firebase_service.get_user_transactions(email)
    anomalies = ml_engine.detect_anomalies(txs)
    return {"anomalies": anomalies}


@app.get("/api/ai/insights")
def get_ai_insights(email: str = "demo@moneymind.com"):
    txs = firebase_service.get_user_transactions(email)
    budgets = firebase_service.get_user_budgets(email)
    total_income = sum(float(t["amount"]) for t in txs if t.get("type") == "income")
    total_expenses = sum(float(t["amount"]) for t in txs if t.get("type") == "expense")
    
    forecast = ml_engine.predict_month_end_spending(txs)
    anomalies = ml_engine.detect_anomalies(txs)
    health = ml_engine.calculate_financial_health_score(total_income, total_expenses, budgets)
    insights = advisor_agent.generate_proactive_insights(
        "User", total_income, total_expenses, txs, budgets, forecast, anomalies
    )
    return {
        "insights": insights,
        "health_score": health,
        "anomalies": anomalies,
        "forecast": forecast
    }


@app.post("/api/ai/chat")
def chat_with_advisor(req: ChatQueryRequest, email: str = "demo@moneymind.com", user_name: str = "Alex"):
    txs = firebase_service.get_user_transactions(email)
    budgets = firebase_service.get_user_budgets(email)
    total_income = sum(float(t["amount"]) for t in txs if t.get("type") == "income")
    total_expenses = sum(float(t["amount"]) for t in txs if t.get("type") == "expense")
    
    forecast = ml_engine.predict_month_end_spending(txs)
    health = ml_engine.calculate_financial_health_score(total_income, total_expenses, budgets)
    
    reply = advisor_agent.answer_query(
        user_name=user_name,
        message=req.message,
        income=total_income,
        expenses=total_expenses,
        transactions=txs,
        budgets=budgets,
        forecast=forecast,
        health_score=health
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
def generate_report(email: str = "demo@moneymind.com", user_name: str = "Alex Johnson"):
    txs = firebase_service.get_user_transactions(email)
    budgets = firebase_service.get_user_budgets(email)
    total_income = sum(float(t["amount"]) for t in txs if t.get("type") == "income")
    total_expenses = sum(float(t["amount"]) for t in txs if t.get("type") == "expense")
    
    health = ml_engine.calculate_financial_health_score(total_income, total_expenses, budgets)
    forecast = ml_engine.predict_month_end_spending(txs)
    
    report = report_generator.generate_report(
        user_name=user_name,
        income=total_income,
        expenses=total_expenses,
        transactions=txs,
        budgets=budgets,
        health_score=health,
        forecast=forecast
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
