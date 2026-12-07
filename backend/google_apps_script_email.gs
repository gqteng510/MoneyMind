/**
 * Google Apps Script Web App for MoneyMind Email Delivery (HTTPS port 443).
 * Deploy while signed in as moneymind.service@gmail.com:
 * 1. Open https://script.google.com -> New project
 * 2. Paste this entire file into Code.gs and click Save
 * 3. Optional security: set SHARED_SECRET below to any password and match EMAIL_WEBHOOK_SECRET in Railway
 * 4. Click Deploy -> New deployment -> Type: Web app
 *    - Execute as: Me (moneymind.service@gmail.com)
 *    - Who has access: Anyone
 * 5. Authorize Gmail permission and copy the Web app URL into Railway's EMAIL_WEBHOOK_URL variable
 */

const SHARED_SECRET = "";

function doPost(e) {
  try {
    const data = JSON.parse((e && e.postData && e.postData.contents) || "{}");

    if (SHARED_SECRET && data.secret !== SHARED_SECRET) {
      return jsonResponse({ sent: false, reason: "Invalid webhook secret" });
    }

    const to = String(data.to || "").trim();
    if (!to || to.indexOf("@") === -1) {
      return jsonResponse({ sent: false, reason: "Valid recipient email is required." });
    }

    const options = {
      htmlBody: data.html || "",
      name: data.from_name || "MoneyMind Alerts"
    };

    if (data.logo_base64) {
      const logoBytes = Utilities.base64Decode(data.logo_base64);
      const logoBlob = Utilities.newBlob(logoBytes, "image/png", "moneymind_logo.png");
      options.inlineImages = { moneymind_logo: logoBlob };
    }

    if (data.pdf_base64 && data.pdf_filename) {
      const pdfBytes = Utilities.base64Decode(data.pdf_base64);
      const pdfBlob = Utilities.newBlob(pdfBytes, "application/pdf", data.pdf_filename);
      options.attachments = [pdfBlob];
    }

    GmailApp.sendEmail(
      to,
      data.subject || "[MoneyMind] Alert",
      data.text || "MoneyMind Notification",
      options
    );

    return jsonResponse({ sent: true, recipient: to, via: "google_apps_script" });
  } catch (err) {
    return jsonResponse({ sent: false, reason: String(err) });
  }
}

function jsonResponse(obj) {
  return ContentService
    .createTextOutput(JSON.stringify(obj))
    .setMimeType(ContentService.MimeType.JSON);
}
