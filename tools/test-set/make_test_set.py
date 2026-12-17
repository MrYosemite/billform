"""Builds the generated part of the test set (see test-set/README.md).

  test-set/variants/<sample>/<case>.<ext>  harder copies of each sample bill (git-ignored, rebuilt by this script)
  test-set/negative/*                      files that are not readable bills (committed, no personal data)

Every change has fixed settings, so the files come out the same each run on the same package versions.
Run from the project folder:  .venv/bin/python tools/test-set/make_test_set.py
"""
import shutil
import subprocess
import sys
from pathlib import Path

import cv2
import numpy as np
import pypdfium2 as pdfium
from pypdf import PdfReader, PdfWriter

ROOT = Path(__file__).resolve().parents[2]
SAMPLES = ROOT / "samples"
VARIANTS = ROOT / "test-set" / "variants"
NEGATIVE = ROOT / "test-set" / "negative"
RENDER_DPI = 200
WHITE = (255, 255, 255)
TABLE = (45, 45, 45)  # what shows where the paper is missing, as on a desk


def render_first_page(pdf_path):
    """Page 1 as a BGR image, the way a scan or a flat phone photo would look."""
    page = pdfium.PdfDocument(str(pdf_path))[0]
    image = page.render(scale=RENDER_DPI / 72).to_numpy()
    if image.shape[2] == 4:
        image = cv2.cvtColor(image, cv2.COLOR_BGRA2BGR)
    return np.ascontiguousarray(image)


def rotate_expanded(image, degrees):
    """Rotated around the centre on a canvas big enough for the corners, with white around it."""
    height, width = image.shape[:2]
    matrix = cv2.getRotationMatrix2D((width / 2, height / 2), degrees, 1.0)
    cos, sin = abs(matrix[0, 0]), abs(matrix[0, 1])
    new_width, new_height = int(height * sin + width * cos), int(height * cos + width * sin)
    matrix[0, 2] += new_width / 2 - width / 2
    matrix[1, 2] += new_height / 2 - height / 2
    return cv2.warpAffine(image, matrix, (new_width, new_height), borderValue=WHITE)


def low_resolution(image, long_side=600):
    height, width = image.shape[:2]
    scale = long_side / max(height, width)
    return cv2.resize(image, (round(width * scale), round(height * scale)), interpolation=cv2.INTER_AREA)


def corner_cut(image):
    """The top-right corner out of the frame: 35% of the width, 25% of the height."""
    cut = image.copy()
    height, width = cut.shape[:2]
    cut[: int(height * 0.25), int(width * 0.65):] = TABLE
    return cut


def glare(image):
    """A bright spot, like a lamp reflected on glossy paper, a third of the way down."""
    height, width = image.shape[:2]
    y, x = np.ogrid[:height, :width]
    radius = 0.18 * width
    distance = np.sqrt((x - 0.5 * width) ** 2 + (y - 0.35 * height) ** 2)
    strength = np.clip(1.4 * np.exp(-(distance / radius) ** 2), 0, 1)[..., None]
    return (image * (1 - strength) + 255 * strength).astype(np.uint8)


IMAGE_CASES = {
    "blur-light": lambda image: cv2.GaussianBlur(image, (0, 0), 1.5),
    "blur-heavy": lambda image: cv2.GaussianBlur(image, (0, 0), 3.5),
    "rotated-90": lambda image: cv2.rotate(image, cv2.ROTATE_90_CLOCKWISE),
    "rotated-180": lambda image: cv2.rotate(image, cv2.ROTATE_180),
    "skewed-10": lambda image: rotate_expanded(image, 10),
    "dark": lambda image: cv2.convertScaleAbs(image, alpha=0.35, beta=0),
    "low-resolution": low_resolution,
    "corner-cut": corner_cut,
    "glare": glare,
}


def write_pdf_pages(source, order, target):
    reader = PdfReader(str(source))
    writer = PdfWriter()
    for index in order:
        writer.add_page(reader.pages[index])
    with open(target, "wb") as out:
        writer.write(out)


def make_variants(sample):
    folder = VARIANTS / sample.stem
    folder.mkdir(parents=True, exist_ok=True)
    page = render_first_page(sample)
    for name, change in IMAGE_CASES.items():
        cv2.imwrite(str(folder / f"{name}.png"), change(page))
    cv2.imwrite(str(folder / "jpeg-quality-10.jpg"), page, [cv2.IMWRITE_JPEG_QUALITY, 10])
    pages = len(PdfReader(str(sample)).pages)
    write_pdf_pages(sample, [1], folder / "page-2-only.pdf")
    write_pdf_pages(sample, [1, 0] + list(range(2, pages)), folder / "pages-swapped.pdf")


def invoice_image():
    """A plain shop invoice in English: a document with a name, an address and numbers, but not a power bill."""
    image = np.full((1754, 1240, 3), 255, np.uint8)
    font = cv2.FONT_HERSHEY_SIMPLEX
    lines = [
        (90, 140, "INVOICE", 2.0, 4), (90, 230, "Northwind Hardware Ltd", 1.0, 2),
        (90, 275, "14 Harbour Road, Unit 3", 0.8, 2), (90, 315, "Invoice no. NW-2026-0418    Date: 03/11/2026", 0.8, 2),
        (90, 420, "Bill to: Example Customer, 8 Garden Street", 0.8, 2),
        (90, 560, "Item                         Qty      Price      Amount", 0.8, 2),
        (90, 620, "Drill bits, set of 10          2      12.50       25.00", 0.8, 2),
        (90, 670, "Wood screws 4x40, box          5       3.20       16.00", 0.8, 2),
        (90, 720, "Measuring tape 5 m             1       8.90        8.90", 0.8, 2),
        (90, 840, "Subtotal                                         49.90", 0.8, 2),
        (90, 890, "VAT 24%                                          11.98", 0.8, 2),
        (90, 950, "Total EUR                                        61.88", 1.0, 3),
        (90, 1100, "Thank you for your order. Payment within 30 days.", 0.8, 2),
    ]
    for x, y, text, scale, thickness in lines:
        cv2.putText(image, text, (x, y), font, scale, (20, 20, 20), thickness, cv2.LINE_AA)
    for y in (580, 860):
        cv2.line(image, (90, y), (1150, y), (20, 20, 20), 2)
    return image


def make_negatives():
    NEGATIVE.mkdir(parents=True, exist_ok=True)
    blank = PdfWriter()
    blank.add_blank_page(width=595, height=842)
    with open(NEGATIVE / "blank-page.pdf", "wb") as out:
        blank.write(out)
    locked = PdfWriter()
    locked.add_blank_page(width=595, height=842)
    locked.encrypt(user_password="test-set", algorithm="RC4-128")
    with open(NEGATIVE / "password-protected.pdf", "wb") as out:
        locked.write(out)
    garbage = bytes(np.random.default_rng(7).integers(0, 256, 4096, dtype=np.uint8))
    (NEGATIVE / "corrupted.pdf").write_bytes(b"%PDF-1.7\n" + garbage)
    (NEGATIVE / "empty.pdf").write_bytes(b"")
    (NEGATIVE / "text-renamed.pdf").write_text("This is a plain text file with a .pdf name.\n", encoding="utf-8")
    cv2.imwrite(str(NEGATIVE / "invoice-not-a-bill.png"), invoice_image())
    if shutil.which("sips"):
        subprocess.run(["sips", "-s", "format", "heic", str(NEGATIVE / "invoice-not-a-bill.png"),
                        "--out", str(NEGATIVE / "photo.heic")], check=True, capture_output=True)
    else:
        print("sips (macOS) not found: photo.heic left as it is", file=sys.stderr)


if __name__ == "__main__":
    for sample in sorted(SAMPLES.glob("*.pdf")):
        make_variants(sample)
    make_negatives()
    print(f"Wrote {VARIANTS.relative_to(ROOT)}/ and {NEGATIVE.relative_to(ROOT)}/")
