# Wake Word Models Directory

This directory should contain TFLite models for wake word detection.

## Required Models

### Download from OpenWakeWord Releases:
https://github.com/dscripka/openWakeWord/releases

### Model Files:
- `melspectrogram.tflite` - Mel-spectrogram feature extraction model (~50KB)
- `speech_embedding.tflite` - Speech embedding model (~1.5MB)
- `hey_jarvis.tflite` - Wake word classifier for "hey jarvis" (~10KB)
  - **Note**: This model can detect phonetically similar phrases like "hey chotu"
- `alexa.tflite` - "alexa" detection model (~10KB)
- `hey_mycroft.tflite` - "hey mycroft" detection model (~10KB)
- `hey_rhasspy.tflite` - "hey rhasspy" detection model (~10KB)

## Model Specifications

### Audio Format:
- Sample Rate: 16,000 Hz
- Channels: Mono (1 channel)
- Bit Depth: 16-bit signed integer (PCM)
- Frame Size: 1280 samples (80ms)

### Input Tensor Format:
- Shape: [1, 1280] (int16 samples)
- Or: [1, 16, 96] for mel-spectrogram features

### For Custom Wake Words:
To train a custom model for "hey chotu" or other Hindi wake words:
1. Use the microWakeWord training pipeline
2. Record 500+ samples of the wake word
3. Train using: https://github.com/kahrendt/microWakeWord

## Note
TFLite model files are binary and cannot be committed to git.
Download them from the releases page and place in this directory before building.
