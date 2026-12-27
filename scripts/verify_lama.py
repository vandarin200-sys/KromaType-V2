"""Checks that the downloaded LaMa model matches what LamaInpainter.kt expects."""

import sys

import numpy as np
import onnxruntime as ort

session = ort.InferenceSession(sys.argv[1], providers=["CPUExecutionProvider"])
inputs = {i.name: i.shape for i in session.get_inputs()}
print("inputs", inputs, "outputs", [(o.name, o.shape) for o in session.get_outputs()])
assert set(inputs) == {"image", "mask"}, inputs

# Diagonal stripes with a square hole.
y, x = np.mgrid[0:512, 0:512]
truth = np.where((x + y) % 32 < 16, 0.2, 0.8).astype(np.float32)
mask = np.zeros((1, 1, 512, 512), np.float32)
mask[..., 200:312, 200:312] = 1
image = np.repeat(truth[None, None], 3, axis=1) * (1 - mask)

out = session.run(None, {"image": image, "mask": mask})[0]
print("output", out.shape, float(out.min()), float(out.max()))
assert out.shape == (1, 3, 512, 512)
assert out.max() > 2, "expected 0..255 output"

error = np.abs(out[0, 0, 200:312, 200:312] / 255 - truth[200:312, 200:312]).mean()
print("mean absolute error in hole", float(error))
# An unfilled (black) hole would score about 0.5.
assert error < 0.25, error
