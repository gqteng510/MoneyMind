# MoneyMind - AI-Powered Mobile Personal Finance Management Application

MoneyMind is a full-featured, AI-driven mobile personal finance management platform. It combines a native Android mobile client, a Python FastAPI microservice powered by Machine Learning (Scikit-Learn, Pandas, NumPy), Firebase authentication & Cloud Firestore integration, and an interactive mobile web simulator for rapid testing.

---

## 📱 App Architecture & User Journey

### 1. Authentication (Register & Login)
- **Register Account**: New users register with Name, Email, and Password. Upon registration, their profile and default budget categories are initialized.
- **Login Account**: Returning users securely authenticate via Firebase Auth or backend verification.
- **Auto-Routing**: Upon successful authentication, users are directly routed to the **Dashboard**.

### 2. Dashboard Page
- **User Greeting**: Displays `"Welcome back, {User Name}"` with personalized avatar and AI quick-launch badge.
- **Total Balance Card**:
  - Live Net Balance calculation (`Income - Expenses`).
  - Income and Expense metrics (`+Income` vs `-Expense`).
  - Financial Health Index Score (`0-100`).
- **Quick Financial Actions**:
  - **Manage Transaction Button**: Add/Delete income and expense transactions with category tagging and real-time balance update.
  - **Manage Budget Button**: View and set monthly category spending limits (Food & Dining, Housing, Utilities, etc.).
  - **Generate Report Button**: Instantly generates an executive monthly financial statement with KPIs, category breakdown, and AI verdict.
- **AI Spending Forecast Banner**: Live prediction of month-end expenditure using Scikit-learn Linear Regression.
- **Recent Transactions Feed**: Detailed list of recent transactions with category icons, timestamps, amounts, and deletion capability.

### 3. Bottom Menu Bar (4 Core Tabs)
1. **Home (`Dashboard`)**: Complete financial command center.
2. **Analysis**:
   - Visual category distribution and percentage breakdowns.
   - Daily spending velocity ($/day) powered by Pandas & NumPy.
3. **Budget**:
   - Category budget caps and progress bars.
   - Dynamic alert indicators (Safe, Warning >80%, and Over-Budget Alert).
4. **AI Insight**:
   - **Interactive AI Financial Assistant Chat**: Ask questions like *"Can I afford a $150 dinner?"*, *"Forecast my spending"*, or *"How can I save more?"*.
   - **ML Spending Forecast**: Predictive Linear Regression on daily cumulative expenditure.
   - **Anomaly Detection**: Scikit-Learn IsolationForest algorithm flagging unusually high spending spikes.

---

## 🛠️ Tech Stack

| Layer | Technologies |
|---|---|
| **Mobile App (Android)** | Kotlin, Jetpack Compose, Material 3, Coroutines, Retrofit 2, OkHttp 3, Navigation Compose |
| **Cloud & Auth** | Firebase Authentication, Cloud Firestore, Firebase Cloud Messaging |
| **Backend API** | Python, FastAPI, Uvicorn, Pydantic |
| **Machine Learning & Analytics** | Scikit-Learn (Linear Regression, IsolationForest), Pandas, NumPy |
| **Simulator & Web Preview** | HTML5, Vanilla CSS Glassmorphism, JavaScript, Google Fonts (Outfit / Plus Jakarta Sans) |

---

## 📂 Project Directory Structure

```text
MoneyMind/
├── android/                         # Native Android Application (Kotlin + Jetpack Compose)
│   ├── build.gradle.kts             # Root Gradle build script
│   ├── settings.gradle.kts          # Module settings
│   ├── gradle.properties
│   └── app/
│       ├── build.gradle.kts         # Dependencies (Compose, Firebase, Retrofit)
│       └── src/main/
│           ├── AndroidManifest.xml  # Permissions (Internet, Push Notifications)
│           └── java/com/moneymind/app/
│               ├── MainActivity.kt  # Root activity & navigation controller
│               ├── data/
│               │   ├── model/Models.kt             # Data classes
│               │   └── remote/MoneyMindApiService.kt # Retrofit interface
│               └── ui/
│                   ├── theme/                      # Glassmorphic dark palette
│                   ├── components/                 # BottomNavBar, Dialogs
│                   └── screens/                    # Auth, Dashboard, Analysis, Budget, AI Insight
│
├── backend/                         # Python AI Microservice (FastAPI + ML)
│   ├── main.py                      # FastAPI REST API routes
│   ├── ml_engine.py                 # Scikit-learn Linear Regression & IsolationForest
│   ├── financial_advisor.py         # Conversational AI finance advisor logic
│   ├── report_generator.py          # Executive financial statement engine
│   ├── firebase_service.py          # Firebase Auth & Firestore adapter
│   ├── requirements.txt             # Python libraries
│   └── run_backend.bat              # 1-click backend launcher
│
├── web_preview/                     # Interactive Mobile Web Simulator
│   └── index.html                   # High-fidelity mobile simulator
│
└── README.md
```

---

## 🚀 How to Run

### Option 1: Instant Mobile Web Simulator (Zero-setup test)
1. Open your browser and navigate to:
   ```text
   http://localhost/MoneyMind/web_preview/
   ```
   *(or double click `d:\laragon\www\MoneyMind\web_preview\index.html` in file explorer)*
2. Try registering a new account or sign in with default credentials (`demo@moneymind.com` / `password123`).
3. Test all features: adding transactions, adjusting budgets, generating financial reports, and chatting with the AI advisor.

### Option 2: Run the Python AI Microservice (FastAPI)
1. In terminal or command prompt:
   ```bash
   cd d:\laragon\www\MoneyMind\backend
   run_backend.bat
   ```
   *Or manually:*
   ```bash
   python -m uvicorn main:app --host 127.0.0.1 --port 8000 --reload
   ```
2. Interactive Swagger API Docs will be available at:
   ```text
   http://127.0.0.1:8000/docs
   ```

### Option 3: Run the Native Android App (Kotlin)
1. Launch **Android Studio**.
2. Click **Open** and select the folder:
   ```text
   d:\laragon\www\MoneyMind\android
   ```
3. Let Gradle sync dependencies.
4. *(Optional)* Add your `google-services.json` from the Firebase Console into `android/app/`.
5. Select an emulator or connected Android device and click **Run** (`Shift + F10`).
