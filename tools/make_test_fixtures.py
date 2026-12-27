"""Regenerates the PSD fixtures in app/src/test/resources with See-through's own code.

    python tools/make_test_fixtures.py path/to/see-through

Every NAME.psd comes with NAME.layers, holding what an independent reader (psd-tools) sees in it, so
the tests compare the app's reader with that rather than with itself.
Needs numpy, pillow, opencv-python and psd-tools 1.14.x. The model code is not needed.
"""
import struct
import sys
import types
from pathlib import Path

import cv2
import numpy as np
from PIL import Image
from psd_tools import PSDImage
from psd_tools.constants import Compression

OUT = Path(__file__).resolve().parent.parent / "app/src/test/resources"


def import_original(repo: Path):
    """The two original functions under test, without pulling in torch and the models."""

    class Anything:
        def __init__(self, *args, **kwargs):
            pass

    def stub(name, **attrs):
        module = types.ModuleType(name)
        module.__dict__.update(attrs)
        sys.modules[name] = module
        return module

    torch = stub("torch", bfloat16=None, float32=None, Tensor=Anything, Generator=Anything)
    torch.nn = stub("torch.nn", functional=stub("torch.nn.functional"), Module=Anything)
    stub("safetensors"), stub("safetensors.torch", load_file=None)
    stub("modules"), stub("modules.layerdiffuse")
    stub(
        "modules.layerdiffuse.diffusers_kdiffusion_sdxl",
        KDiffusionStableDiffusionXLPipeline=Anything, UNetFrameConditionModel=Anything,
    )
    stub("modules.layerdiffuse.vae", TransparentVAE=Anything)
    stub("modules.layerdiffuse.layerdiff3d", UNetFrameConditionModel=Anything)
    stub("modules.marigold", MarigoldDepthPipeline=Anything)
    stub("utils.torch_utils", seed_everything=None, img2tensor=None, tensor2img=None)
    sys.path.insert(0, str(repo / "common"))
    from utils.inference_utils import part_lr_split
    from utils.io_utils import save_psd

    return save_psd, part_lr_split


def blob(size, *ellipses):
    """Colourful noise that shows wherever one of the soft-edged ellipses covers it."""
    w, h = size
    alpha = np.zeros((h, w), np.uint8)
    for cx, cy, rx, ry in ellipses:
        one = np.zeros_like(alpha)
        cv2.ellipse(one, (cx, cy), (rx, ry), 0, 0, 360, 255, -1, cv2.LINE_AA)
        alpha = np.maximum(alpha, cv2.GaussianBlur(one, (0, 0), 1.2))
    colour = np.random.default_rng(w * h).integers(0, 256, (h // 4 + 1, w // 4 + 1, 3), np.uint8)
    colour = colour.repeat(4, 0).repeat(4, 1)[:h, :w]
    return np.dstack([colour, alpha])


def dump(path: Path):
    """What psd-tools reads: per layer name, position, size, visibility, opacity and ARGB pixels."""
    with open(path.with_suffix(".layers"), "wb") as f:
        layers = [layer for layer in PSDImage.open(path).descendants() if not layer.is_group()]
        f.write(struct.pack(">i", len(layers)))
        for layer in layers:
            name = layer.name.encode()
            image = layer.composite(force=True) if layer.has_mask() and "mask" in layer.name else layer.topil()
            rgba = np.array(image.convert("RGBA")).astype(np.uint32)
            assert rgba.shape[:2] == (layer.height, layer.width), layer.name
            argb = rgba[..., 3] << 24 | rgba[..., 0] << 16 | rgba[..., 1] << 8 | rgba[..., 2]
            f.write(struct.pack(">H", len(name)) + name)
            f.write(struct.pack(">4i", layer.left, layer.top, layer.width, layer.height))
            f.write(struct.pack(">2B", layer.visible, layer.opacity))
            f.write(argb.astype(">u4").tobytes())


def pipeline(save_psd):
    """The two files a finished job consists of."""
    parts = []
    for name, x, y, size, shape in [
        ("back hair", 8, 2, (48, 56), (24, 28, 20, 24)),
        ("face", 18, 14, (28, 32), (14, 16, 10, 12)),
        ("handwear-r", 0, 30, (17, 31), (8, 15, 5, 11)),
        ("front hair", 12, 4, (41, 23), (20, 11, 17, 8)),
    ]:
        image = blob(size, shape)
        depth = np.where(image[..., 3] > 10, 40 * len(parts) + image[..., 0] // 8, 255).astype(np.uint8)
        parts.append({"tag": name, "img": image, "depth": depth, "xyxy": [x, y, x + size[0], y + size[1]]})
    save_psd(str(OUT / "pipeline.psd"), parts, 64, 64)
    save_psd(str(OUT / "pipeline_depth.psd"), parts, 64, 64, mode="L", img_key="depth")


def variants():
    """What other programs may write: every compression, groups, hidden and see-through layers."""
    psd = PSDImage.new("RGBA", (40, 30), depth=8)
    image = Image.fromarray(blob((21, 17), (10, 8, 8, 6)))
    for i, compression in enumerate(Compression):
        psd.create_pixel_layer(image, f"compression {i}", i, 2 * i, compression)
    psd.create_pixel_layer(image, "", 5, 5).name = "앞머리"  # set later, so it is stored as Unicode
    psd.create_pixel_layer(image, "faint", 6, 6, opacity=128)
    psd.create_pixel_layer(image, "hidden", 7, 7).visible = False
    psd.create_pixel_layer(image, "outside", -4, -6)
    psd.create_pixel_layer(image, "outside", 20, 30)
    grouped = psd.create_pixel_layer(image, "grouped", 9, 9)
    psd.create_group([grouped], "group")
    masked = psd.create_pixel_layer(image, "masked", 4, 4)
    fade = Image.fromarray(np.tile(np.linspace(0, 255, 15).astype(np.uint8), (9, 1)))
    masked.remove_mask()  # psd-tools adds one that repeats the transparency
    masked.create_mask(fade, top=6, left=7)
    psd.save(OUT / "variants.psd")


def split(save_psd, part_lr_split):
    """A pair of blobs plus specks, and the two sides the original makes of it."""
    image = blob((90, 60), (20, 30, 11, 20), (66, 28, 14, 17), (44, 6, 2, 2), (40, 52, 1, 2))
    h, w = image.shape[:2]
    part = {
        "img": image.copy(), "mask": image[..., 3] > 10, "xyxy": [5, 3, 5 + w, 3 + h],
        "depth": np.full((h, w), 0.5, np.float32),
    }
    sides = part_lr_split("handwear", part)
    assert list(sides) == ["handwear-r", "handwear-l"]
    whole = {"tag": "handwear", "img": image, "xyxy": [5, 3, 5 + w, 3 + h]}
    save_psd(str(OUT / "split.psd"), [whole, *sides.values()], 100, 100)


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    save, lr_split = import_original(Path(sys.argv[1]))
    OUT.mkdir(parents=True, exist_ok=True)
    pipeline(save), variants(), split(save, lr_split)
    for fixture in ("pipeline", "pipeline_depth", "variants", "split"):
        dump(OUT / f"{fixture}.psd")
        print(fixture, (OUT / f"{fixture}.psd").stat().st_size, "bytes")
