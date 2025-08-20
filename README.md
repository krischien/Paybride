# PayBridge

PayBridge is an Android application that serves as an automated payment bridge for GCash and PayMaya transactions. The app runs as a foreground service and handles payment notifications, automating cash-out operations and transaction monitoring.

## Features

- **Automated Transaction Processing**: Handles GCash and PayMaya cash-out operations automatically
- **Notification Monitoring**: Listens for payment notifications from GCash and PayMaya apps
- **Foreground Service**: Runs continuously in the background to process transactions
- **API Integration**: Communicates with backend servers for job processing and reporting
- **Transaction Parsing**: Extracts payment details (amount, reference) from notifications

## Architecture

The app consists of several key components:

- **AgentForegroundService**: Main service that orchestrates all operations
- **AutomatorService**: Handles automated interactions with payment apps
- **NotificationBus**: Event system for handling notifications
- **GcashParser**: Parses GCash notification content
- **ApiClient**: Handles HTTP communication with backend services

## Requirements

- Android API Level 26 (Android 8.0) or higher
- Accessibility permissions for automated interactions
- Notification access permissions
- Internet connection for API communication

## Installation

1. Clone this repository
2. Open the project in Android Studio
3. Build and install the APK on your device
4. Grant necessary permissions (Accessibility, Notification Access)
5. Configure server URL and device ID in the app settings

## Configuration

The app requires configuration of:
- Server base URL for API communication
- Device ID for identification
- Payment app credentials (handled through automated flows)

## Usage

1. Start the PayBridge service
2. The app will automatically monitor for payment notifications
3. When a job is received from the server, it will execute the corresponding payment action
4. Transaction results are reported back to the server

## Development

This project uses:
- Kotlin as the primary language
- Android Gradle Plugin with Kotlin DSL
- OkHttp for networking
- Coroutines for asynchronous operations

### Building

```bash
./gradlew assembleDebug
```

### Testing

```bash
./gradlew test
```

## License

This project is proprietary software. All rights reserved.

## Contributing

This is a private project. Contact the development team for contribution guidelines.
