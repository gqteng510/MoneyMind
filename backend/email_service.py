"""
MoneyMind Email Notification Service
Sends styled HTML + plain-text alert emails via SMTP (e.g., Gmail STARTTLS).
Configuration is read from environment variables or backend/email_config.json.
"""

import base64
import html
import json
import os
import smtplib
import ssl
from datetime import datetime
from email.message import EmailMessage
from typing import Any, Dict, Optional

import requests


CONFIG_FILE = os.path.join(os.path.dirname(__file__), "email_config.json")
OUTBOX_LOG_FILE = os.path.join(os.path.dirname(__file__), "email_outbox.log")
LOCAL_LOGO_FILE = os.path.join(os.path.dirname(__file__), "app_logo_emblem.png")
ANDROID_LOGO_FILE = os.path.normpath(
    os.path.join(
        os.path.dirname(__file__),
        "..",
        "android",
        "app",
        "src",
        "main",
        "res",
        "drawable",
        "app_logo_emblem.png",
    )
)
LOGO_FILE = LOCAL_LOGO_FILE if os.path.exists(LOCAL_LOGO_FILE) else ANDROID_LOGO_FILE


class EmailNotificationService:
    def _load_config(self) -> Dict[str, Any]:
        cfg: Dict[str, Any] = {
            "smtp_host": os.environ.get("SMTP_HOST", "smtp.gmail.com"),
            "smtp_port": int(os.environ.get("SMTP_PORT", "587")),
            "smtp_user": os.environ.get("SMTP_USER", ""),
            "smtp_password": os.environ.get("SMTP_PASSWORD", ""),
            "from_name": os.environ.get("SMTP_FROM_NAME", "MoneyMind Alerts"),
            "use_ssl": os.environ.get("SMTP_USE_SSL", "false").lower() == "true",
            "email_webhook_url": os.environ.get("EMAIL_WEBHOOK_URL", ""),
            "email_webhook_secret": os.environ.get("EMAIL_WEBHOOK_SECRET", ""),
        }
        if os.path.exists(CONFIG_FILE):
            try:
                with open(CONFIG_FILE, "r", encoding="utf-8") as f:
                    file_cfg = json.load(f)
                for key in (
                    "smtp_host",
                    "smtp_port",
                    "smtp_user",
                    "smtp_password",
                    "from_name",
                    "use_ssl",
                    "email_webhook_url",
                    "email_webhook_secret",
                ):
                    if key in file_cfg and file_cfg[key] not in (None, ""):
                        cfg[key] = file_cfg[key]
                cfg["smtp_port"] = int(cfg["smtp_port"])
            except Exception:
                pass
        return cfg

    def is_configured(self) -> bool:
        cfg = self._load_config()
        has_webhook = bool(str(cfg.get("email_webhook_url", "")).strip())
        has_smtp = bool(str(cfg.get("smtp_user", "")).strip() and str(cfg.get("smtp_password", "")).strip())
        return has_webhook or has_smtp

    def _log_attempt(self, to_email: str, title: str, status: str, detail: str = "") -> None:
        try:
            ts = datetime.now().strftime("%Y-%m-%d %H:%M:%S")
            with open(OUTBOX_LOG_FILE, "a", encoding="utf-8") as f:
                f.write(f"[{ts}] to={to_email} | title={title} | status={status} | {detail}\n")
        except Exception:
            pass

    def _build_email_content(
        self,
        title: str,
        body: str,
        alert_type: str,
    ) -> Dict[str, Any]:
        badge_color = "#F43F5E" if "exceed" in title.lower() else "#D4AF37"
        badge_label = html.escape(alert_type.replace("_", " ").upper())
        safe_title = html.escape(title)
        safe_body = html.escape(body)

        logo_bytes: Optional[bytes] = None
        if os.path.exists(LOGO_FILE):
            try:
                with open(LOGO_FILE, "rb") as img_f:
                    logo_bytes = img_f.read()
            except Exception:
                logo_bytes = None

        logo_cell = (
            '<td style="width: 56px; padding-right: 14px; vertical-align: middle;">'
            '<div style="width: 48px; height: 48px; background-color: #FFFFFF; border-radius: 12px; '
            'padding: 4px; text-align: center; box-sizing: border-box;">'
            '<img src="cid:moneymind_logo" width="40" height="40" alt="MoneyMind" '
            'style="display: block; border: 0; margin: 0 auto;" />'
            "</div></td>"
            if logo_bytes
            else ""
        )

        subject = f"[MoneyMind] {title}"
        text_body = (
            f"MoneyMind Notification\n\n{title}\n{body}\n\n"
            f"Sent: {datetime.now().strftime('%Y-%m-%d %H:%M:%S')}"
        )
        html_body = f"""
        <div style="font-family: 'Segoe UI', Arial, sans-serif; background-color: #0A0F1D; padding: 24px; color: #F8FAFC;">
          <div style="max-width: 520px; margin: 0 auto; background-color: #131B2E; border: 1px solid #1E2D45; border-radius: 16px; overflow: hidden;">
            <div style="background: linear-gradient(135deg, #F5D061, #D4AF37); padding: 16px 22px; color: #0A0F1D;">
              <table role="presentation" cellpadding="0" cellspacing="0" border="0" style="width: 100%; border-collapse: collapse;">
                <tr>
                  {logo_cell}
                  <td style="vertical-align: middle;">
                    <h2 style="margin: 0; font-size: 20px; font-weight: 800; color: #0A0F1D;">MoneyMind</h2>
                    <p style="margin: 2px 0 0 0; font-size: 12px; font-weight: 600; color: #1E293B;">AI-Powered Financial Analytics</p>
                  </td>
                </tr>
              </table>
            </div>
            <div style="padding: 22px;">
              <span style="display: inline-block; background-color: {badge_color}; color: #FFFFFF; font-size: 11px; font-weight: bold; padding: 4px 10px; border-radius: 999px; margin-bottom: 12px;">
                {badge_label}
              </span>
              <h3 style="margin: 0 0 10px 0; color: #F8FAFC; font-size: 17px;">{safe_title}</h3>
              <p style="margin: 0 0 18px 0; color: #94A3B8; font-size: 14px; line-height: 1.6;">{safe_body}</p>
              <hr style="border: none; border-top: 1px solid #1E2D45; margin: 16px 0;" />
              <p style="margin: 0; color: #64748B; font-size: 12px;">
                Sent automatically from MoneyMind • {datetime.now().strftime('%Y-%m-%d %H:%M:%S')}
              </p>
            </div>
          </div>
        </div>
        """
        return {
            "subject": subject,
            "text": text_body,
            "html": html_body,
            "logo_bytes": logo_bytes,
        }

    def _send_via_webhook(
        self,
        webhook_url: str,
        webhook_secret: str,
        to_email: str,
        title: str,
        from_name: str,
        content: Dict[str, Any],
        attachment_bytes: Optional[bytes],
        attachment_filename: Optional[str],
    ) -> Dict[str, Any]:
        payload: Dict[str, Any] = {
            "to": to_email,
            "subject": content["subject"],
            "text": content["text"],
            "html": content["html"],
            "from_name": from_name,
        }
        if webhook_secret:
            payload["secret"] = webhook_secret
        if content.get("logo_bytes"):
            payload["logo_base64"] = base64.b64encode(content["logo_bytes"]).decode("ascii")
        if attachment_bytes and attachment_filename:
            payload["pdf_base64"] = base64.b64encode(attachment_bytes).decode("ascii")
            payload["pdf_filename"] = attachment_filename

        try:
            resp = requests.post(webhook_url, json=payload, timeout=25, allow_redirects=True)
            ctype = (resp.headers.get("content-type") or "").lower()
            if "json" not in ctype:
                reason = (
                    f"Webhook returned HTTP {resp.status_code} ({ctype or 'non-JSON'}). "
                    "In Google Apps Script, deploy Web App with Execute as: Me and Who has access: Anyone."
                )
                self._log_attempt(to_email, title, "FAILED_WEBHOOK", reason)
                return {"sent": False, "reason": reason}

            data = resp.json()
            if data.get("sent"):
                self._log_attempt(to_email, title, "SENT_WEBHOOK")
                return {"sent": True, "recipient": to_email, "title": title, "via": "webhook"}

            reason = str(data.get("reason") or f"Webhook rejected request (HTTP {resp.status_code})")
            self._log_attempt(to_email, title, "FAILED_WEBHOOK", reason)
            return {"sent": False, "reason": reason}
        except Exception as exc:
            err = str(exc)
            self._log_attempt(to_email, title, "FAILED_WEBHOOK", err)
            return {"sent": False, "reason": err}

    def send_email(
        self,
        to_email: str,
        title: str,
        body: str,
        alert_type: str = "spending_alert",
        attachment_bytes: Optional[bytes] = None,
        attachment_filename: Optional[str] = None,
    ) -> Dict[str, Any]:
        clean_to = (to_email or "").strip()
        if not clean_to or "@" not in clean_to:
            return {"sent": False, "reason": "Valid recipient email is required."}

        cfg = self._load_config()
        from_name = str(cfg["from_name"]).strip() or "MoneyMind Alerts"
        webhook_url = str(cfg.get("email_webhook_url", "")).strip()
        webhook_secret = str(cfg.get("email_webhook_secret", "")).strip()

        content = self._build_email_content(title=title, body=body, alert_type=alert_type)

        if webhook_url:
            return self._send_via_webhook(
                webhook_url=webhook_url,
                webhook_secret=webhook_secret,
                to_email=clean_to,
                title=title,
                from_name=from_name,
                content=content,
                attachment_bytes=attachment_bytes,
                attachment_filename=attachment_filename,
            )

        smtp_user = str(cfg["smtp_user"]).strip()
        smtp_password = str(cfg["smtp_password"]).strip()
        smtp_host = str(cfg["smtp_host"]).strip()
        smtp_port = int(cfg["smtp_port"])

        if not smtp_user or not smtp_password:
            reason = (
                "SMTP credentials not configured. Set EMAIL_WEBHOOK_URL (recommended for cloud) "
                "or SMTP_USER / SMTP_PASSWORD environment variables."
            )
            self._log_attempt(clean_to, title, "SKIPPED_NO_CREDENTIALS", reason)
            return {"sent": False, "reason": reason}

        msg = EmailMessage()
        msg["Subject"] = content["subject"]
        msg["From"] = f"{from_name} <{smtp_user}>"
        msg["To"] = clean_to
        msg.set_content(content["text"])
        msg.add_alternative(content["html"], subtype="html")

        if content.get("logo_bytes"):
            try:
                msg.get_payload()[1].add_related(
                    content["logo_bytes"],
                    maintype="image",
                    subtype="png",
                    cid="moneymind_logo",
                    filename="moneymind_logo.png",
                )
            except Exception:
                pass

        if attachment_bytes and attachment_filename:
            msg.add_attachment(
                attachment_bytes,
                maintype="application",
                subtype="pdf",
                filename=attachment_filename,
            )

        try:
            context = ssl.create_default_context()
            if cfg.get("use_ssl") or smtp_port == 465:
                with smtplib.SMTP_SSL(smtp_host, smtp_port, context=context, timeout=15) as server:
                    server.login(smtp_user, smtp_password)
                    server.send_message(msg)
            else:
                with smtplib.SMTP(smtp_host, smtp_port, timeout=15) as server:
                    server.ehlo()
                    server.starttls(context=context)
                    server.ehlo()
                    server.login(smtp_user, smtp_password)
                    server.send_message(msg)

            self._log_attempt(clean_to, title, "SENT")
            return {"sent": True, "recipient": clean_to, "title": title}
        except Exception as exc:
            err = str(exc)
            if "101" in err or "unreachable" in err.lower() or "timed out" in err.lower():
                err = f"{err} (Outbound SMTP blocked by host; configure EMAIL_WEBHOOK_URL for HTTPS delivery)"
            self._log_attempt(clean_to, title, "FAILED", err)
            return {"sent": False, "reason": err}


email_service = EmailNotificationService()
