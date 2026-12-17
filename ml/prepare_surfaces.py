"""Prepare the ADE20K monitor on Python 3.10 with tensorflow==2.10.0 and numpy<2."""
import hashlib
from io import BytesIO
from pathlib import Path
import sys
import tarfile
from urllib.request import urlopen

import numpy as np
import tensorflow as tf

NAME = "deeplabv3_mnv2_ade20k_train_2018_12_03"
URL = f"https://storage.googleapis.com/download.tensorflow.org/models/{NAME}.tar.gz"
SHA = "9565ccd0f43dc5fa92e4b99537049890c27e420527a76f28265e861c6f55776c"
DEST = Path(__file__).resolve().parents[1] / "android/app/src/main/assets/models/ade225.tflite"


def convert(data):
    if hashlib.sha256(data).hexdigest() != SHA:
        raise ValueError("Unexpected DeepLab checkpoint")
    with tarfile.open(fileobj=BytesIO(data)) as archive:
        graph = tf.compat.v1.GraphDef.FromString(
            archive.extractfile(NAME + "/frozen_inference_graph.pb").read())
    # Fully convolutional network. Adapt fixed stride-8 pooling and decoder grids.
    for node in graph.node:
        node.attr.pop("_output_shapes", None)
        if node.name == "sub_7":
            node.ClearField("input")
            node.ClearField("attr")
            node.op = "Placeholder"
            node.attr["dtype"].type = tf.float32.as_datatype_enum
        if node.op == "AvgPool":
            node.attr["ksize"].list.i[:] = [1, 29, 29, 1]
        if node.name in ("ResizeBilinear/size", "decoder/ResizeBilinear/size",
                         "decoder/ResizeBilinear_1/size"):
            side = 57 if node.name.startswith("decoder") else 29
            node.attr["value"].tensor.CopyFrom(tf.make_tensor_proto([side, side]))

    graph = tf.compat.v1.graph_util.extract_sub_graph(graph, ["logits/semantic/BiasAdd"])

    @tf.function(input_signature=[tf.TensorSpec([1, 225, 225, 3], tf.float32)], autograph=False)
    def segment(rgb):
        logits, = tf.graph_util.import_graph_def(
            graph, input_map={"sub_7:0": rgb},
            return_elements=["logits/semantic/BiasAdd:0"])
        probs = tf.nn.softmax(logits)
        return tf.stack([tf.cast(tf.argmax(probs, -1, output_type=tf.int32), tf.float32),
                         tf.reduce_max(probs, -1)], axis=-1)

    converter = tf.lite.TFLiteConverter.from_concrete_functions([segment.get_concrete_function()])
    converter.optimizations = [tf.lite.Optimize.DEFAULT]
    converter.target_spec.supported_types = [tf.float16]
    model = converter.convert()
    engine = tf.lite.Interpreter(model_content=model, num_threads=1)
    engine.allocate_tensors()
    engine.set_tensor(engine.get_input_details()[0]["index"], np.zeros((1, 225, 225, 3), np.float32))
    engine.invoke()
    result = engine.get_tensor(engine.get_output_details()[0]["index"])
    if result.shape != (1, 57, 57, 2) or not np.isfinite(result).all():
        raise ValueError("Unexpected segmentation output")
    DEST.write_bytes(model)
    print(DEST, len(model), hashlib.sha256(model).hexdigest())


if __name__ == "__main__":
    if len(sys.argv) == 2:
        convert(Path(sys.argv[1]).read_bytes())
    else:
        with urlopen(URL, timeout=120) as response:
            convert(response.read())
