# eyePhone ML Pipeline

Since our dev host has 5.8 GB RAM and no NVIDIA GPU (`B1`), model export and Milestone 2 hazard fine-tuning run via reproducible scripts designed for Google Colab / Kaggle GPUs.

## Quick Export (Milestone 1 — CPU-First `320×320` INT8)

```bash
pip install ultralytics tensorflow
python ml/export_yolo11n.py --imgsz 320
```

This writes `android/app/src/main/assets/models/yolo11n_int8.tflite` (gitignored). Rebuild the Android APK afterward so Gradle packages the model uncompressed into `assets/models/`.

## Optional offline relative depth

From the repository root, in a separate Python 3.10 environment, run

```sh
python -m pip install tensorflow==2.10.0 "numpy<2"
python ml/prepare_midas.py
```

The script downloads [MiDaS Small FP16](https://huggingface.co/litert-community/MiDaS-small),
checks its SHA-256, moves externally stored weights into inline TFLite buffers
and retargets the graph to 128×128 before a test inference. Keep the old midas_small_256_fp16.tflite outside assets to avoid packaging both models. Rebuild the app to package the ignored model.
The MIT notice is in the Android models directory. No runtime download occurs.

## Optional offline scene features

Run `python ml/prepare_surfaces.py` in the same TensorFlow 2.10 environment.
The script verifies a pinned [TensorFlow DeepLab MobileNetV2 ADE20K checkpoint](https://github.com/tensorflow/models/blob/master/research/deeplab/g3doc/model_zoo.md),
adapts the frozen graph to 225×225, and exports FP16 weights to
`android/app/src/main/assets/models/ade225.tflite`. Move any old ade257.tflite out of assets before rebuilding to avoid packaging it too.
The input uses RGB scaled to [-1, 1]. Each output cell contains a one-based
[ADE20K label](https://github.com/CSAILVision/semantic-segmentation-pytorch/blob/master/data/object150_info.csv)
and its softmax score. Zero is background. Verify third-party model terms before redistribution.
