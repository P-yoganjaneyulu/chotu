# CHOTU — Android AI Voice Assistant & Phone Automation

**An open-source, on-device AI voice assistant that automates your Android phone. No root. No ADB. Just press and speak.**

![Kotlin](https://img.shields.io/badge/Kotlin-7F52FF?style=flat&logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Compose-4285F4?style=flat&logo=jetpackcompose&logoColor=white)
![minSdk](https://img.shields.io/badge/minSdk-26-brightgreen)
![License](https://img.shields.io/badge/License-MIT-blue)
![Made in India](https://img.shields.io/badge/Made%20in-India-orange)

---

## What is Chotu?

Chotu is an event-driven, AI-powered phone automation system that transforms any Android phone into an intelligent assistant. Long-press the home button, speak a command, and Chotu sees your screen, understands your intent, and executes multi-step actions across any app — automatically.

It solves a fundamental Android problem: **apps don't talk to each other.** Download a PDF in Gmail and forward it on WhatsApp. Receive an OTP and paste it into another app. Complete a payment, screenshot the receipt, and send it. Chotu bridges this gap without requiring a computer or root access.

---

## Features

| Feature | Description |
|---------|-------------|
| **🎤 Voice Control** | Tap-to-talk with multi-provider STT (Android/Groq) and TTS (Android/Sarvam/Google/ElevenLabs) |
| **👁️ Screen Understanding** | AI-powered UI analysis using a 5-model VLM cascade (Gemini → Claude → GPT-4o → Qwen → GLM) |
| **🤖 UI Automation** | Tap, swipe, type, and navigate across any app via AccessibilityService + Shizuku |
| **🔊 Wake Word Detection** | "Hey Chotu" triggers hands-free activation via on-device TensorFlow Lite |
| **🛡️ 3-Layer Safety Guard** | HealthGuard + ScreenGuard + IntentGuard prevent actions on sensitive screens (banking, passwords, payments) |
| **🔐 Privacy-First** | SQLCipher AES-256-GCM encryption; screenshots deleted after use; data never leaves device without permission |
| **🌐 Multi-Language** | UI and voice support for English, Hindi, Telugu, Tamil, Bengali |
| **📝 Macro Recorder** | Record and replay interaction sequences with automatic sensitive data filtering |
| **🧩 Skill System** | Extensible intent-based task execution with lifecycle management and registry |
| **💪 Resilience** | Circuit breaker, bulkhead isolation, and exponential backoff retry patterns |

---

## Architecture

```
SENSORS → EVENT BUS (SharedFlow) → STATE CORE → INTENT ENGINE → TOOLS → ACCESSIBILITY SERVICE
                ↕
          MEMORY SYSTEM (4-tier)
                ↕
          AGENT LOOP (LLM-as-Router)
```

The system follows a strict unidirectional data flow:
- **Sensors** (Screen, Voice, World, Signal) emit events — they never make decisions
- **StateCore** processes events immutably via a pure-function `EventProcessor` — single-threaded for deterministic state transitions
- **IntentEngine** routes commands through a two-tier system:
  - **FastPathRouter** — rule-based pattern matching (<8ms response)
  - **ChotuAgentLoop** — Groq LLM-powered reasoning for complex multi-step tasks
- **Tools** execute via a 3-layer Safety Guard (Health → Screen → Intent)
- **ChotuAccessibilityService** dispatches gestures (tap, swipe, type) system-wide

Three Android services coordinate with zero direct coupling:
- **ChotuAccessibilityService** — Screen observation + gesture dispatch
- **AssistantService** — Foreground orchestration + state management
- **ChotuOverlayService** — Visual feedback overlay

All communicate exclusively through a shared SharedFlow event bus.

---

## Tech Stack

| Layer | Technology |
|-------|-----------|
| Language | Kotlin |
| UI | Jetpack Compose + Material 3 + custom clay/glass design system |
| DI | Hilt (v2.50) with KSP |
| Database | Room + SQLCipher (AES-256-GCM encrypted) |
| Async | Kotlin Coroutines + SharedFlow EventBus |
| AI Pipeline | Gemini 2.0 Flash → Claude Sonnet 4 → GPT-4o → Qwen2.5-VL → GLM-5 Plus |
| LLM Router | Groq LLM (fast path <8ms + agent loop for complex reasoning) |
| Wake Word | TensorFlow Lite on-device inference |
| System Access | Shizuku — elevated permissions without root |
| Analytics | Firebase Crashlytics + Analytics |
| Build | Gradle KTS, minSdk 26 (Android 8.0+), targetSdk 34 (Android 14) |

---

## Getting Started

### Prerequisites
- Android Studio Hedgehog (2023.1.1) or later
- Android SDK 26+
- JDK 17

### Setup

1. **Clone the repository**
   ```bash
   git clone https://github.com/P-yoganjaneyulu/chotu.git
   cd chotu
   ```

2. **Configure API keys** (create `api_keys.properties` in the project root)
   ```properties
   GROQ_API_KEY=your_groq_api_key
   GEMINI_API_KEY=your_gemini_api_key
   ```

3. **Build the project**
   ```bash
   ./gradlew assembleDebug
   ```

4. **Install on device**
   ```bash
   ./gradlew installDebug
   ```

5. **Grant permissions** — Enable Accessibility Service and Shizuku when prompted on first launch.

---

## Safety & Privacy (Non-Negotiable)

- ✅ Never completes a payment without user confirmation
- ✅ Never stores screenshots after processing
- ✅ Only activates on home-button press
- ✅ Never reads SMS messages
- ✅ User can stop Chotu instantly at any time
- ✅ All data encrypted at rest (SQLCipher AES-256-GCM)
- ✅ No data leaves the device without explicit user permission

---

## Project Structure

```
app/
├── src/main/java/com/chotu/
│   ├── agent/          — LLM agent loop, fast path routing, session management
│   ├── behavior/       — Predictive behavior engine, bulkhead, background workers
│   ├── cache/          — Multi-level cache with semantic embedding similarity
│   ├── contracts/      — Core interfaces and factory abstractions
│   ├── core/           — EventBus, StateCore, 4-tier Memory, response models
│   ├── di/             — Hilt dependency injection modules
│   ├── hotword/        — TensorFlow Lite wake word detection
│   ├── macro/          — Recording, playback, and sensitive data filtering
│   ├── mcp/            — Model Context Protocol server integration
│   ├── platform/       — Accessibility service, input execution, Shizuku bridge
│   ├── resilience/     — Circuit breaker, retry mechanisms
│   ├── safety/         — 3-layer guard system (health, screen, intent)
│   ├── sensors/        — Screen, voice, world, signal data sources
│   ├── skill/          — Skill registry, lifecycle, intent routing
│   ├── tools/          — Intent engine, VLM gateway, execution tools
│   ├── ui/             — Compose screens, overlay, design system
│   ├── util/           — Memory manager, error handling, language mapper
│   └── voice/          — Multi-provider STT/TTS pipeline
├── src/test/            — Unit tests (behavior, core, safety, tools)
├── src/androidTest/     — Integration tests (macro, platform, safety)
└── schemas/             — Room database schema exports
```

---

## Commit History

This repository follows a structured commit history using [Conventional Commits](https://www.conventionalcommits.org/), organized by architectural layer. Each commit represents one logical unit — build system, core architecture, platform services, safety, sensors, voice pipeline, tools, agents, features, resilience, UI, and tests.

---

## License

[![License](https://img.shields.io/badge/License-MIT-blue)](LICENSE)

This project is licensed under the MIT License — see the [LICENSE](LICENSE) file for details.

---

<p align="center">Made in India. With ❤️ and engineering.</p>
