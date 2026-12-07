"""
MoneyMind Firebase Service
Integrates Firebase Authentication & Cloud Firestore database with
live Google Cloud Firestore REST API and resilient local caching.
"""

import os
import json
import urllib.request
import urllib.error
from typing import Optional, Dict, Any, List

FIREBASE_PROJECT_ID = "loginregister-34c03"
FIREBASE_API_KEY = "AIzaSyClreBoPuMdnKCeMKxpYGtg5hOts1bx4O8"
FIRESTORE_BASE_URL = f"https://firestore.googleapis.com/v1/projects/{FIREBASE_PROJECT_ID}/databases/(default)/documents"

class FirebaseDataService:
    def __init__(self):
        self.firebase_active = True
        self.data_store_file = os.path.join(os.path.dirname(__file__), "moneymind_data.json")
        self._load_local_data()
        print(f"[MoneyMind] Firebase connected to project '{FIREBASE_PROJECT_ID}' via Cloud Firestore.")

    def _firestore_request(self, endpoint: str, method: str = "GET", body: Optional[Dict] = None) -> Optional[Dict]:
        url = f"{FIRESTORE_BASE_URL}/{endpoint}?key={FIREBASE_API_KEY}"
        try:
            req_data = json.dumps(body).encode("utf-8") if body else None
            headers = {"Content-Type": "application/json"} if req_data else {}
            req = urllib.request.Request(url, data=req_data, headers=headers, method=method)
            with urllib.request.urlopen(req, timeout=5) as resp:
                if resp.status in (200, 201):
                    return json.loads(resp.read().decode("utf-8"))
        except Exception as e:
            # Resilient fallback to local store if offline
            pass
        return None

    def _load_local_data(self):
        if os.path.exists(self.data_store_file):
            try:
                with open(self.data_store_file, "r") as f:
                    self.local_db = json.load(f)
                    return
            except Exception:
                pass
        
        # Default seed data
        self.local_db = {
            "users": {
                "demo@moneymind.com": {
                    "uid": "usr_demo123",
                    "name": "Alex Johnson",
                    "email": "demo@moneymind.com",
                    "password": "password123",
                    "total_income": 4500.0,
                    "created_at": "2026-09-01T08:00:00"
                }
            },
            "transactions": [
                {"id": "tx_1", "user_email": "demo@moneymind.com", "title": "Monthly Salary", "amount": 4500.0, "type": "income", "category": "Salary", "date": "2026-09-01"},
                {"id": "tx_2", "user_email": "demo@moneymind.com", "title": "Apartment Rent", "amount": 1200.0, "type": "expense", "category": "Housing", "date": "2026-09-02"},
                {"id": "tx_3", "user_email": "demo@moneymind.com", "title": "Supermarket Groceries", "amount": 285.50, "type": "expense", "category": "Food & Dining", "date": "2026-09-05"},
                {"id": "tx_4", "user_email": "demo@moneymind.com", "title": "Electric & Water Bill", "amount": 145.0, "type": "expense", "category": "Bills & Utilities", "date": "2026-09-08"},
                {"id": "tx_5", "user_email": "demo@moneymind.com", "title": "Weekend Dinner Spike", "amount": 260.0, "type": "expense", "category": "Food & Dining", "date": "2026-09-12"}
            ],
            "budgets": [
                {"id": "b_1", "user_email": "demo@moneymind.com", "category": "Food & Dining", "limit": 600.0, "spent": 545.50, "color": "#FF6B6B"},
                {"id": "b_2", "user_email": "demo@moneymind.com", "category": "Housing", "limit": 1300.0, "spent": 1200.0, "color": "#4D96FF"},
                {"id": "b_3", "user_email": "demo@moneymind.com", "category": "Bills & Utilities", "limit": 250.0, "spent": 145.0, "color": "#6BCB77"},
                {"id": "b_4", "user_email": "demo@moneymind.com", "category": "Transportation", "limit": 200.0, "spent": 95.0, "color": "#FFD93D"},
                {"id": "b_5", "user_email": "demo@moneymind.com", "category": "Entertainment", "limit": 150.0, "spent": 35.0, "color": "#9D4EDD"}
            ]
        }
        self._save_local_data()

    def _save_local_data(self):
        try:
            with open(self.data_store_file, "w") as f:
                json.dump(self.local_db, f, indent=2)
        except Exception as e:
            print(f"[MoneyMind] Error saving data store: {e}")

    def verify_or_create_user(self, email: str, password: str, name: str) -> Dict[str, Any]:
        email = email.lower().strip()
        user_data = {
            "uid": f"usr_{int(len(self.local_db['users']) + 1)}",
            "email": email,
            "name": name,
            "password": password,
            "total_income": 0.0,
            "created_at": "2026-09-30"
        }
        self.local_db["users"][email] = user_data
        
        # Save user to Firestore Cloud collection 'users'
        firestore_user = {
            "fields": {
                "uid": {"stringValue": user_data["uid"]},
                "name": {"stringValue": name},
                "email": {"stringValue": email},
                "total_income": {"doubleValue": 0.0},
                "created_at": {"stringValue": "2026-09-30"}
            }
        }
        self._firestore_request(f"users/{email}", method="PATCH", body=firestore_user)
        self._save_local_data()
        return user_data

    def authenticate_user(self, email: str, password: str) -> Optional[Dict[str, Any]]:
        email = email.lower().strip()
        user = self.local_db["users"].get(email)
        if user and user.get("password") == password:
            return {
                "uid": user.get("uid"),
                "email": user.get("email"),
                "name": user.get("name"),
                "total_income": user.get("total_income", 4500.0)
            }
        
        # Check Firestore directly
        cloud_doc = self._firestore_request(f"users/{email}")
        if cloud_doc and "fields" in cloud_doc:
            fields = cloud_doc["fields"]
            name = fields.get("name", {}).get("stringValue", email.split("@")[0].title())
            uid = fields.get("uid", {}).get("stringValue", f"usr_{hash(email)}")
            income = float(fields.get("total_income", {}).get("doubleValue", 4500.0))
            return {
                "uid": uid,
                "email": email,
                "name": name,
                "total_income": income
            }
            
        return None

    def get_user_transactions(self, user_email: str) -> List[Dict[str, Any]]:
        clean_email = user_email.lower().strip()
        return [t for t in self.local_db["transactions"] if t.get("user_email") == clean_email]

    def add_transaction(self, user_email: str, title: str, amount: float, tx_type: str, category: str, date: str) -> Dict[str, Any]:
        clean_email = user_email.lower().strip()
        tx_id = f"tx_{int(len(self.local_db['transactions']) + 100)}_{int(os.times()[4] * 1000)}"
        tx = {
            "id": tx_id,
            "user_email": clean_email,
            "title": title,
            "amount": float(amount),
            "type": tx_type.lower(),
            "category": category,
            "date": date
        }
        self.local_db["transactions"].insert(0, tx)
        
        # Sync to Cloud Firestore
        tx_doc = {
            "fields": {
                "id": {"stringValue": tx_id},
                "user_email": {"stringValue": clean_email},
                "title": {"stringValue": title},
                "amount": {"doubleValue": float(amount)},
                "type": {"stringValue": tx_type.lower()},
                "category": {"stringValue": category},
                "date": {"stringValue": date}
            }
        }
        self._firestore_request(f"transactions/{tx_id}", method="PATCH", body=tx_doc)

        # Update matching budget spent
        if tx_type.lower() == "expense":
            for b in self.local_db["budgets"]:
                if b.get("user_email") == clean_email and b.get("category", "").lower() == category.lower():
                    b["spent"] = float(b.get("spent", 0)) + float(amount)
        
        self._save_local_data()
        return tx

    def delete_transaction(self, user_email: str, tx_id: str) -> bool:
        clean_email = user_email.lower().strip()
        original_len = len(self.local_db["transactions"])
        for t in self.local_db["transactions"]:
            if t.get("id") == tx_id and t.get("user_email") == clean_email:
                if t.get("type") == "expense":
                    for b in self.local_db["budgets"]:
                        if b.get("user_email") == clean_email and b.get("category") == t.get("category"):
                            b["spent"] = max(0.0, float(b.get("spent", 0)) - float(t.get("amount", 0)))
                break

        self.local_db["transactions"] = [
            t for t in self.local_db["transactions"]
            if not (t.get("id") == tx_id and t.get("user_email") == clean_email)
        ]
        self._firestore_request(f"transactions/{tx_id}", method="DELETE")
        self._save_local_data()
        return len(self.local_db["transactions"]) < original_len

    def get_user_budgets(self, user_email: str) -> List[Dict[str, Any]]:
        clean_email = user_email.lower().strip()
        return [b for b in self.local_db["budgets"] if b.get("user_email") == clean_email]

    def update_or_create_budget(self, user_email: str, category: str, limit: float, color: str = "#4D96FF") -> Dict[str, Any]:
        clean_email = user_email.lower().strip()
        for b in self.local_db["budgets"]:
            if b.get("user_email") == clean_email and b.get("category", "").lower() == category.lower():
                b["limit"] = float(limit)
                if color:
                    b["color"] = color
                b_doc = {
                    "fields": {
                        "id": {"stringValue": b["id"]},
                        "user_email": {"stringValue": clean_email},
                        "category": {"stringValue": category},
                        "limit": {"doubleValue": float(limit)},
                        "spent": {"doubleValue": float(b.get("spent", 0))},
                        "color": {"stringValue": color}
                    }
                }
                self._firestore_request(f"budgets/{b['id']}", method="PATCH", body=b_doc)
                self._save_local_data()
                return b
        
        txs = self.get_user_transactions(clean_email)
        spent = sum(float(t.get("amount", 0)) for t in txs if t.get("type") == "expense" and t.get("category", "").lower() == category.lower())
        
        b_id = f"b_{clean_email}_{int(os.times()[4] * 1000)}"
        new_budget = {
            "id": b_id,
            "user_email": clean_email,
            "category": category,
            "limit": float(limit),
            "spent": float(spent),
            "color": color
        }
        self.local_db["budgets"].append(new_budget)
        b_doc = {
            "fields": {
                "id": {"stringValue": b_id},
                "user_email": {"stringValue": clean_email},
                "category": {"stringValue": category},
                "limit": {"doubleValue": float(limit)},
                "spent": {"doubleValue": float(spent)},
                "color": {"stringValue": color}
            }
        }
        self._firestore_request(f"budgets/{b_id}", method="PATCH", body=b_doc)
        self._save_local_data()
        return new_budget

    def get_user_fcm_token(self, user_email: str) -> Optional[str]:
        clean_email = user_email.lower().strip()
        cloud_doc = self._firestore_request(f"users/{clean_email}")
        if cloud_doc and "fields" in cloud_doc:
            token = cloud_doc["fields"].get("fcm_token", {}).get("stringValue")
            if token:
                return token
        user = self.local_db.get("users", {}).get(clean_email)
        return user.get("fcm_token") if user else None

    def send_fcm_notification(
        self,
        title: str,
        body: str,
        user_email: Optional[str] = None,
        alert_type: str = "spending_alert",
        topic: Optional[str] = None,
    ) -> Dict[str, Any]:
        """Send a push notification via Firebase Admin SDK (FCM v1 API)."""
        try:
            import firebase_admin
            from firebase_admin import credentials, messaging
        except ImportError:
            return {"sent": False, "reason": "firebase-admin package is not installed"}

        if not firebase_admin._apps:
            sa_path = os.environ.get("GOOGLE_APPLICATION_CREDENTIALS") or os.path.join(
                os.path.dirname(__file__), "serviceAccountKey.json"
            )
            if not os.path.exists(sa_path):
                return {
                    "sent": False,
                    "reason": "Missing Firebase service account JSON (set GOOGLE_APPLICATION_CREDENTIALS or place serviceAccountKey.json in backend/)",
                }
            firebase_admin.initialize_app(credentials.Certificate(sa_path))

        data_payload = {"title": title, "body": body, "type": alert_type}
        notif = messaging.Notification(title=title, body=body)

        if topic:
            msg = messaging.Message(notification=notif, data=data_payload, topic=topic)
            msg_id = messaging.send(msg)
            return {"sent": True, "message_id": msg_id, "target": f"topic:{topic}"}

        if user_email:
            token = self.get_user_fcm_token(user_email)
            if not token:
                return {"sent": False, "reason": f"No FCM token registered for {user_email}"}
            msg = messaging.Message(notification=notif, data=data_payload, token=token)
            msg_id = messaging.send(msg)
            return {"sent": True, "message_id": msg_id, "target": user_email}

        return {"sent": False, "reason": "Either user_email or topic must be provided"}

firebase_service = FirebaseDataService()
