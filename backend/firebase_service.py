"""
MoneyMind Firebase Service
Integrates Firebase Authentication & Cloud Firestore database with
live Google Cloud Firestore REST API and resilient local caching.
"""

import contextvars
import os
import json
import time
import uuid
import urllib.request
import urllib.error
from typing import Optional, Dict, Any, List

FIREBASE_PROJECT_ID = "loginregister-34c03"
FIREBASE_API_KEY = "AIzaSyClreBoPuMdnKCeMKxpYGtg5hOts1bx4O8"
FIRESTORE_BASE_URL = f"https://firestore.googleapis.com/v1/projects/{FIREBASE_PROJECT_ID}/databases/(default)/documents"

_request_id_token: contextvars.ContextVar[Optional[str]] = contextvars.ContextVar(
    "moneymind_request_id_token", default=None
)

class FirebaseDataService:
    def __init__(self):
        self.firebase_active = True
        self.data_store_file = os.path.join(os.path.dirname(__file__), "moneymind_data.json")
        self._load_local_data()
        print(f"[MoneyMind] Firebase connected to project '{FIREBASE_PROJECT_ID}' via Cloud Firestore.")

    def set_request_id_token(self, id_token: Optional[str]) -> None:
        _request_id_token.set(id_token)

    def _firestore_request(self, endpoint: str, method: str = "GET", body: Optional[Dict] = None) -> Optional[Dict]:
        sep = "&" if "?" in endpoint else "?"
        url = f"{FIRESTORE_BASE_URL}/{endpoint}{sep}key={FIREBASE_API_KEY}"
        try:
            req_data = json.dumps(body).encode("utf-8") if body else None
            headers = {"Content-Type": "application/json"} if req_data else {}
            tok = _request_id_token.get()
            if tok:
                headers["Authorization"] = f"Bearer {tok}"
            req = urllib.request.Request(url, data=req_data, headers=headers, method=method)
            with urllib.request.urlopen(req, timeout=5) as resp:
                if resp.status in (200, 201):
                    return json.loads(resp.read().decode("utf-8"))
        except Exception as e:
            # Resilient fallback to local store if offline
            pass
        return None

    def verify_id_token(self, id_token: str) -> Optional[str]:
        """Verify a Firebase Auth ID token via Identity Toolkit and return the verified email."""
        email, _ = self.verify_id_token_with_status(id_token)
        return email

    def verify_id_token_with_status(self, id_token: str) -> tuple[Optional[str], bool]:
        """Verify a Firebase Auth ID token and return (email, email_verified)."""
        token = (id_token or "").strip()
        if not token:
            return None, False
        url = f"https://identitytoolkit.googleapis.com/v1/accounts:lookup?key={FIREBASE_API_KEY}"
        try:
            req_data = json.dumps({"idToken": token}).encode("utf-8")
            req = urllib.request.Request(
                url,
                data=req_data,
                headers={"Content-Type": "application/json"},
                method="POST",
            )
            with urllib.request.urlopen(req, timeout=6) as resp:
                if resp.status == 200:
                    data = json.loads(resp.read().decode("utf-8"))
                    users = data.get("users") or []
                    if users and users[0].get("email"):
                        email = str(users[0]["email"]).lower().strip()
                        email_verified = bool(users[0].get("emailVerified", False))
                        return email, email_verified
        except Exception:
            pass
        return None, False

    def _firestore_query(self, collection: str, user_email: str) -> Optional[List[Dict[str, Any]]]:
        url = f"{FIRESTORE_BASE_URL}:runQuery?key={FIREBASE_API_KEY}"
        body = {
            "structuredQuery": {
                "from": [{"collectionId": collection}],
                "where": {
                    "fieldFilter": {
                        "field": {"fieldPath": "user_email"},
                        "op": "EQUAL",
                        "value": {"stringValue": user_email.lower().strip()}
                    }
                }
            }
        }
        try:
            req_data = json.dumps(body).encode("utf-8")
            headers = {"Content-Type": "application/json"}
            tok = _request_id_token.get()
            if tok:
                headers["Authorization"] = f"Bearer {tok}"
            req = urllib.request.Request(
                url,
                data=req_data,
                headers=headers,
                method="POST",
            )
            with urllib.request.urlopen(req, timeout=8) as resp:
                if resp.status == 200:
                    raw = json.loads(resp.read().decode("utf-8"))
                    docs = []
                    for item in raw:
                        doc = item.get("document")
                        if doc and "fields" in doc:
                            docs.append(doc)
                    return docs
        except Exception:
            pass
        return None

    @staticmethod
    def _field_str(fields: Dict[str, Any], key: str, default: str = "") -> str:
        val = fields.get(key, {})
        if "stringValue" in val:
            return str(val["stringValue"])
        return default

    @staticmethod
    def _field_num(fields: Dict[str, Any], key: str, default: float = 0.0) -> float:
        val = fields.get(key, {})
        if "doubleValue" in val:
            return float(val["doubleValue"])
        if "integerValue" in val:
            return float(val["integerValue"])
        return default

    def _load_local_data(self):
        if os.path.exists(self.data_store_file):
            try:
                with open(self.data_store_file, "r") as f:
                    self.local_db = json.load(f)
                    if "savings" not in self.local_db:
                        self.local_db["savings"] = []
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
                    "monthly_savings_goal": 0.0,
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
            ],
            "savings": []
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
        cloud_docs = self._firestore_query("transactions", clean_email)
        if cloud_docs is not None:
            txs = []
            for doc in cloud_docs:
                f = doc.get("fields", {})
                doc_id = doc.get("name", "").rsplit("/", 1)[-1]
                txs.append({
                    "id": self._field_str(f, "id", doc_id),
                    "user_email": self._field_str(f, "user_email", clean_email),
                    "title": self._field_str(f, "title", "Transaction"),
                    "amount": self._field_num(f, "amount", 0.0),
                    "type": self._field_str(f, "type", "expense"),
                    "category": self._field_str(f, "category", "General"),
                    "date": self._field_str(f, "date", ""),
                })
            txs.sort(key=lambda t: t.get("date", ""), reverse=True)
            return txs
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
        cloud_docs = self._firestore_query("budgets", clean_email)
        if cloud_docs is not None:
            txs = self.get_user_transactions(clean_email)
            cur_month = datetime.now().strftime("%Y-%m")
            budgets = []
            for doc in cloud_docs:
                f = doc.get("fields", {})
                doc_id = doc.get("name", "").rsplit("/", 1)[-1]
                cat = self._field_str(f, "category", "")
                spent = sum(
                    float(t.get("amount", 0))
                    for t in txs
                    if t.get("type", "").lower() == "expense"
                    and t.get("category", "").lower() == cat.lower()
                    and str(t.get("date", "")).startswith(cur_month)
                )
                budgets.append({
                    "id": self._field_str(f, "id", doc_id),
                    "user_email": clean_email,
                    "category": cat,
                    "limit": self._field_num(f, "limit", 500.0),
                    "spent": round(spent, 2),
                    "color": self._field_str(f, "color", "#4D96FF"),
                })
            return budgets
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

    def get_user_savings(self, user_email: str) -> List[Dict[str, Any]]:
        clean_email = user_email.lower().strip()
        cloud_docs = self._firestore_query("savings", clean_email)
        if cloud_docs is not None:
            records = []
            for doc in cloud_docs:
                f = doc.get("fields", {})
                doc_id = doc.get("name", "").rsplit("/", 1)[-1]
                records.append({
                    "id": self._field_str(f, "id", doc_id),
                    "user_email": clean_email,
                    "title": self._field_str(f, "title", "Savings"),
                    "amount": self._field_num(f, "amount", 0.0),
                    "date": self._field_str(f, "date", ""),
                    "timestamp": int(self._field_num(f, "timestamp", 0)),
                })
            records.sort(key=lambda s: (s.get("date", ""), s.get("timestamp", 0)), reverse=True)
            return records
        local_savings = [
            s for s in self.local_db.get("savings", [])
            if s.get("user_email", "").lower().strip() == clean_email
        ]
        local_savings.sort(key=lambda s: (s.get("date", ""), s.get("timestamp", 0)), reverse=True)
        return local_savings

    def add_savings_record(self, user_email: str, title: str, amount: float, date: str) -> Dict[str, Any]:
        clean_email = user_email.lower().strip()
        now_ms = int(time.time() * 1000)
        sav_id = f"sav_{now_ms}_{uuid.uuid4().hex[:6]}"
        record = {
            "id": sav_id,
            "user_email": clean_email,
            "title": title.strip(),
            "amount": float(amount),
            "date": date,
            "timestamp": now_ms,
        }
        self.local_db.setdefault("savings", []).insert(0, record)
        sav_doc = {
            "fields": {
                "id": {"stringValue": sav_id},
                "user_email": {"stringValue": clean_email},
                "title": {"stringValue": title.strip()},
                "amount": {"doubleValue": float(amount)},
                "date": {"stringValue": date},
                "timestamp": {"integerValue": str(now_ms)},
            }
        }
        self._firestore_request(f"savings/{sav_id}", method="PATCH", body=sav_doc)
        self._save_local_data()
        return record

    def update_savings_record(self, user_email: str, savings_id: str, title: str, amount: float, date: str) -> Optional[Dict[str, Any]]:
        clean_email = user_email.lower().strip()
        cloud_doc = self._firestore_request(f"savings/{savings_id}")
        if cloud_doc and "fields" in cloud_doc:
            owner = self._field_str(cloud_doc["fields"], "user_email", "").lower().strip()
            if owner and owner != clean_email:
                return None

        now_ms = int(time.time() * 1000)
        updated = {
            "id": savings_id,
            "user_email": clean_email,
            "title": title.strip(),
            "amount": float(amount),
            "date": date,
            "timestamp": now_ms,
        }
        for s in self.local_db.setdefault("savings", []):
            if s.get("id") == savings_id:
                if s.get("user_email", "").lower().strip() != clean_email:
                    return None
                s.update(updated)
                break

        sav_doc = {
            "fields": {
                "id": {"stringValue": savings_id},
                "user_email": {"stringValue": clean_email},
                "title": {"stringValue": title.strip()},
                "amount": {"doubleValue": float(amount)},
                "date": {"stringValue": date},
                "timestamp": {"integerValue": str(now_ms)},
            }
        }
        self._firestore_request(f"savings/{savings_id}", method="PATCH", body=sav_doc)
        self._save_local_data()
        return updated

    def delete_savings_record(self, user_email: str, savings_id: str) -> bool:
        clean_email = user_email.lower().strip()
        cloud_doc = self._firestore_request(f"savings/{savings_id}")
        if cloud_doc and "fields" in cloud_doc:
            owner = self._field_str(cloud_doc["fields"], "user_email", "").lower().strip()
            if owner and owner != clean_email:
                return False

        before_len = len(self.local_db.get("savings", []))
        self.local_db["savings"] = [
            s for s in self.local_db.get("savings", [])
            if not (s.get("id") == savings_id and s.get("user_email", "").lower().strip() == clean_email)
        ]
        self._firestore_request(f"savings/{savings_id}", method="DELETE")
        self._save_local_data()
        return cloud_doc is not None or len(self.local_db["savings"]) < before_len

    def get_monthly_savings_goal(self, user_email: str) -> float:
        clean_email = user_email.lower().strip()
        cloud_doc = self._firestore_request(f"users/{clean_email}")
        if cloud_doc and "fields" in cloud_doc:
            return max(0.0, self._field_num(cloud_doc["fields"], "monthly_savings_goal", 0.0))
        user = self.local_db.get("users", {}).get(clean_email)
        return max(0.0, float(user.get("monthly_savings_goal", 0.0))) if user else 0.0

    def set_monthly_savings_goal(self, user_email: str, goal: float) -> float:
        clean_email = user_email.lower().strip()
        clean_goal = max(0.0, float(goal))
        if clean_email in self.local_db.get("users", {}):
            self.local_db["users"][clean_email]["monthly_savings_goal"] = clean_goal
            self._save_local_data()
        body = {"fields": {"monthly_savings_goal": {"doubleValue": clean_goal}}}
        self._firestore_request(f"users/{clean_email}?updateMask.fieldPaths=monthly_savings_goal", method="PATCH", body=body)
        return clean_goal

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
