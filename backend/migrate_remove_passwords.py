"""
One-time Firebase Admin SDK migration script to remove legacy plaintext
'password' fields from Firestore `users` documents while preserving all
other user profile fields.

Usage:
  1. Download a Firebase Admin SDK service account JSON from:
     Firebase Console -> Project Settings -> Service Accounts -> Generate new private key
  2. Set GOOGLE_APPLICATION_CREDENTIALS=/path/to/serviceAccountKey.json (or pass --key)
  3. Dry-run (default, reads & reports only):
       python backend/migrate_remove_passwords.py --key /path/to/key.json
  4. Backup + Apply:
       python backend/migrate_remove_passwords.py --key /path/to/key.json --backup backup_users.json --apply
"""

import argparse
import json
from datetime import datetime
from pathlib import Path

import firebase_admin
from firebase_admin import credentials, firestore


def init_firestore(key_path: str | None):
    if not firebase_admin._apps:
        if key_path:
            cred = credentials.Certificate(key_path)
            firebase_admin.initialize_app(cred)
        else:
            firebase_admin.initialize_app()
    return firestore.client()


def run_migration(key_path: str | None, backup_path: str | None, apply: bool) -> None:
    db = init_firestore(key_path)
    users_ref = db.collection("users")
    docs = list(users_ref.stream())

    print(f"Scanned {len(docs)} document(s) in `users`.")
    docs_with_password = []
    backup_records = {}

    for doc in docs:
        data = doc.to_dict() or {}
        backup_records[doc.id] = data
        if "password" in data:
            docs_with_password.append(doc)

    print(f"Documents containing legacy `password` field: {len(docs_with_password)}")

    if backup_path:
        out_file = Path(backup_path)
        payload = {
            "exported_at": datetime.utcnow().isoformat() + "Z",
            "collection": "users",
            "count": len(backup_records),
            "documents": backup_records,
        }
        out_file.write_text(json.dumps(payload, indent=2, default=str), encoding="utf-8")
        print(f"Backup written to: {out_file.resolve()}")

    if not apply:
        print("DRY-RUN complete. No Firestore documents were modified. Pass --apply to delete `password` fields.")
        return

    if not docs_with_password:
        print("Nothing to update. All `users` documents are already clean.")
        return

    updated = 0
    for doc in docs_with_password:
        doc.reference.update({"password": firestore.DELETE_FIELD})
        updated += 1

    print(f"Migration complete: removed `password` field from {updated} document(s). All other fields preserved.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="Remove legacy plaintext password fields from Firestore users collection.")
    parser.add_argument("--key", default=None, help="Path to Firebase Admin SDK service account JSON.")
    parser.add_argument("--backup", default=None, help="Optional JSON path to back up all users documents first.")
    parser.add_argument("--apply", action="store_true", help="Actually delete `password` fields (default is dry-run).")
    args = parser.parse_args()
    run_migration(key_path=args.key, backup_path=args.backup, apply=args.apply)
