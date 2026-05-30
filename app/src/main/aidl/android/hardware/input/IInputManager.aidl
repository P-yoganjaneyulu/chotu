package android.hardware.input;

import android.view.InputEvent;

/**
 * IInputManager AIDL interface.
 * 
 * This interface provides access to the system input manager for injecting
 * input events at the hardware level. Events injected through this interface
 * bypass the normal touch event pipeline and work with:
 * - Games
 * - Flutter apps
 * - React Native apps
 * - Custom input handling
 * 
 * Access via Shizuku Binder IPC:
 * val binder = ShizukuBinderWrapper(SystemServiceHelper.getSystemService("input"))
 * val inputManager = IInputManager.Stub.asInterface(binder)
 * inputManager.injectInputEvent(event, INJECT_INPUT_EVENT_MODE_WAIT_FOR_FINISH)
 *
 * Requires: android.permission.INJECT_EVENTS (signature/privileged)
 * With Shizuku: Available when Shizuku started via ADB or root.
 *
 * {@hide}
 */
interface IInputManager {
    /**
     * Injection mode: Wait for the input event to be finished processing.
     */
    const int INJECT_INPUT_EVENT_MODE_WAIT_FOR_FINISH = 2;

    /**
     * Injection mode: Asynchronous injection.
     */
    const int INJECT_INPUT_EVENT_MODE_ASYNC = 1;

    /**
     * Injects an input event into the input stream.
     * 
     * @param event The input event to inject
     * @param mode Injection mode (WAIT_FOR_FINISH or ASYNC)
     * @return true if injection succeeded, false otherwise
     */
    boolean injectInputEvent(in InputEvent event, int mode);

    /**
     * Gets the list of input devices.
     */
    String[] getInputDeviceNames();

    /**
     * Gets input device by id.
     */
    int getInputDevice(int deviceId);

    /**
     * Checks if an input device is enabled.
     */
    boolean isInputDeviceEnabled(int deviceId);
}
