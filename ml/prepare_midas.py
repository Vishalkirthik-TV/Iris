"""Provision the pinned MiDaS Small asset. Python 3.10, tensorflow==2.10.0, numpy<2."""
from hashlib import sha256
from pathlib import Path
from urllib.request import urlopen

import flatbuffers
import numpy as np
import tensorflow as tf
from tensorflow.lite.python import schema_py_generated as schema

NAME = "midas_small_256_fp16.tflite"
REV = "60029dd423757afaed8f7a38fb4042b105ca1f6e"
URL = f"https://huggingface.co/litert-community/MiDaS-small/resolve/{REV}/{NAME}"
SHA = "bec9bce704789e504ec306196fcb0aabe90fd25c2b9d7db382339741950890ca"
TARGET = Path(__file__).resolve().parents[1] / "android/app/src/main/assets/models" / "midas_small_128_fp16.tflite"


def resize_graph(model, height, width):
    """Retarget the fixed spatial dimensions of this pinned fully convolutional graph."""
    graph = model.subgraphs[0]
    ops = schema.BuiltinOperator
    sizes = 0
    for op in graph.operators:
        kind = model.operatorCodes[op.opcodeIndex].builtinCode
        if kind == ops.DEQUANTIZE:  # constant convolution weights, not activations
            continue
        if kind not in (ops.CONV_2D, ops.DEPTHWISE_CONV_2D, ops.ADD, ops.RELU,
                        ops.RESIZE_BILINEAR, ops.RESHAPE):
            raise ValueError("Unexpected MiDaS operator")
        if kind in (ops.RESIZE_BILINEAR, ops.RESHAPE):
            buf = model.buffers[graph.tensors[op.inputs[1]].buffer]
            dims = np.frombuffer(buf.data, np.int32).copy()
            dims[-2:] = dims[-2:] * [height, width] // 256
            buf.data = dims.view(np.uint8)
            if kind == ops.RESHAPE and op.builtinOptions is not None:
                op.builtinOptions.newShape = dims
            sizes += 1
        for idx in op.outputs:
            tensor = graph.tensors[idx]
            tensor.shape = tensor.shape.copy()
            tensor.shape[1:3] = tensor.shape[1:3] * [height, width] // 256
    if sizes != 6:
        raise ValueError("Unexpected MiDaS resize count")
    graph.tensors[graph.inputs[0]].shape = np.array([1, height, width, 3], np.int32)


def inline_weights(raw):
    """Move offset-backed constants into the tensor buffers for older LiteRT readers."""
    source = schema.Model.GetRootAsModel(raw, 0)
    model = schema.ModelT.InitFromObj(source)
    for i, buffer in enumerate(model.buffers):
        table = source.Buffers(i)._tab
        if not table.Offset(6):
            continue
        offset = table.Get(flatbuffers.number_types.Uint64Flags, table.Pos + table.Offset(6))
        if not offset:
            continue
        length = table.Get(flatbuffers.number_types.Uint64Flags, table.Pos + table.Offset(8))
        if not length or offset + length > len(raw):
            raise ValueError("Invalid buffer range")
        buffer.data = np.frombuffer(raw, np.uint8, length, offset)
        if hasattr(buffer, "offset"):
            buffer.offset = buffer.size = 0
    resize_graph(model, 128, 128)
    builder = flatbuffers.Builder(len(raw))
    builder.Finish(model.Pack(builder), file_identifier=b"TFL3")
    return bytes(builder.Output())


def main():
    with urlopen(URL, timeout=120) as response:
        raw = response.read()
    if sha256(raw).hexdigest() != SHA:
        raise ValueError("Unexpected MiDaS checkpoint")
    data = inline_weights(raw)
    engine = tf.lite.Interpreter(model_content=data, num_threads=2)
    engine.allocate_tensors()
    engine.set_tensor(engine.get_input_details()[0]["index"], np.zeros((1, 128, 128, 3), np.float32))
    engine.invoke()
    output = engine.get_tensor(engine.get_output_details()[0]["index"])
    if output.shape != (1, 128, 128) or not np.isfinite(output).all():
        raise ValueError("Unexpected depth output")
    TARGET.write_bytes(data)
    print(TARGET, sha256(data).hexdigest())


if __name__ == "__main__":
    main()
