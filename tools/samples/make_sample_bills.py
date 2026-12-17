"""Builds the two sample bills in samples/: fictional Greek electricity bills, made for testing.

  samples/sample_1.pdf  a text PDF; the mailing address differs from the supply address
  samples/sample_2.pdf  an image-only PDF (a "scan"), with another layout and one address only

Every name, address, number and the supplier itself are made up, and each page is watermarked
"SAMPLE - NOT A REAL BILL". The expected values are in samples/reference-values.json.

Needs Google Chrome (to print the HTML to PDF) and the packages in tools/test-set/requirements.txt.
Run from the project folder:  .venv/bin/python tools/samples/make_sample_bills.py
"""
import os
import subprocess
import tempfile
from pathlib import Path

import cv2
import pypdfium2 as pdfium

ROOT = Path(__file__).resolve().parents[2]
SAMPLES = ROOT / "samples"
CHROME = os.environ.get("CHROME", "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome")
SCAN_DPI = 150

STYLE = """
@page { size: A4; margin: 0; }
* { box-sizing: border-box; }
body { margin: 0; font-family: Arial, Helvetica, sans-serif; color: #222; }
.page { position: relative; width: 210mm; height: 297mm; padding: 14mm 14mm; overflow: hidden; page-break-after: always; }
.page:last-child { page-break-after: auto; }
.watermark { position: absolute; top: 120mm; left: -20mm; width: 250mm; transform: rotate(-30deg);
  text-align: center; font-size: 34pt; font-weight: bold; color: rgba(200, 0, 0, .13); letter-spacing: 2px; }
.footer { position: absolute; bottom: 8mm; left: 14mm; right: 14mm; font-size: 8pt; color: #a00;
  border-top: 1px solid #ccc; padding-top: 2mm; text-align: center; }
table { border-collapse: collapse; width: 100%; font-size: 9.5pt; }
td, th { padding: 1.4mm 2mm; text-align: left; vertical-align: top; }
.num { text-align: right; }
.small { font-size: 8pt; color: #555; }
"""

WATERMARK = '<div class="watermark">SAMPLE - NOT A REAL BILL</div>'
FOOTER = '<div class="footer">SAMPLE - NOT A REAL BILL · Φανταστικά στοιχεία για δοκιμές · Fictional data for testing</div>'


def sample_1():
    """Text PDF. Holder and mailing address in the envelope window; a separate supply address below."""
    return f"""<!DOCTYPE html><html lang="el"><head><meta charset="utf-8"><style>{STYLE}
.head {{ display: flex; justify-content: space-between; height: 62mm; }}
.brand {{ width: 95mm; }}
.logo {{ display: inline-block; padding: 3mm 5mm; background: #1d5c8c; color: #fff; font-weight: bold; font-size: 15pt; border-radius: 2mm; }}
.window {{ width: 57mm; margin-top: 18mm; font-size: 10.5pt; line-height: 1.5; }}  /* inside the top-right 35% x 25% */
h1 {{ font-size: 13pt; background: #1d5c8c; color: #fff; padding: 2mm 4mm; margin: 0 0 4mm; }}
.totals {{ display: flex; gap: 6mm; margin: 6mm 0 8mm; }}
.box {{ flex: 1; border: 1px solid #1d5c8c; padding: 3mm 4mm; }}
.big {{ font-size: 18pt; font-weight: bold; }}
.supply td:first-child {{ width: 58mm; color: #444; }}
.supply {{ border: 1px solid #999; }}
.supply tr:nth-child(odd) {{ background: #f1f5f9; }}
</style></head><body>
<div class="page">{WATERMARK}
  <div class="head">
    <div class="brand">
      <div class="logo">ΦΑΝΤΑΣΤΙΚΗ ΕΝΕΡΓΕΙΑ</div>
      <p class="small">ΦΑΝΤΑΣΤΙΚΗ ΕΝΕΡΓΕΙΑ Α.Ε. (φανταστική εταιρεία)<br>Οδός Μύθου 1, 000 00 Ουτοπία<br>
      ΑΦΜ: 000000000 · Τηλ.: 000 000 0000<br>www.example.invalid</p>
    </div>
    <div class="window">
      ΔΟΚΙΜΟΠΟΥΛΟΣ ΓΕΩΡΓΙΟΣ<br>ΑΛΛΗΛΟΓΡΑΦΙΑΣ 5<br>152 31 ΧΑΛΑΝΔΡΙ
    </div>
  </div>
  <h1>Λογαριασμός Ρεύματος · Οικιακό Τιμολόγιο Γ1</h1>
  <table>
    <tr><td>Αριθμός λογαριασμού: ΦΕ-2026-000123</td><td>Ημερομηνία έκδοσης: 02/12/2026</td></tr>
    <tr><td>Περίοδος κατανάλωσης: 01/10/2026 - 30/11/2026</td><td>Ημέρες: 61</td></tr>
  </table>
  <div class="totals">
    <div class="box">Ποσό πληρωμής<div class="big">87,40 €</div></div>
    <div class="box">Λήξη προθεσμίας πληρωμής<div class="big">05/01/2027</div></div>
    <div class="box">Κωδικός πληρωμής<div class="big" style="font-size:12pt">RF00 0000 0000 0001 23</div></div>
  </div>
  <h1>Στοιχεία παροχής</h1>
  <table class="supply">
    <tr><td>Αριθμός παροχής</td><td><b>1 23456780-01 4</b></td></tr>
    <tr><td>Διεύθυνση παροχής</td><td>ΠΑΡΑΔΕΙΓΜΑΤΟΣ 12, 113 62 ΑΘΗΝΑ</td></tr>
    <tr><td>Αριθμός πελάτη</td><td>300000111222</td></tr>
    <tr><td>Αριθμός μετρητή</td><td>45678901</td></tr>
    <tr><td>Συμφωνημένη ισχύς</td><td>8 kVA</td></tr>
  </table>
  <p class="small" style="margin-top:6mm">Ο λογαριασμός αποστέλλεται στη διεύθυνση αλληλογραφίας που έχετε δηλώσει.</p>
  {FOOTER}
</div>
<div class="page">{WATERMARK}
  <h1>Ανάλυση χρεώσεων</h1>
  <table>
    <tr><th>Χρέωση</th><th class="num">Ποσό (€)</th></tr>
    <tr><td>Χρέωση προμήθειας ενέργειας (412 kWh)</td><td class="num">51,30</td></tr>
    <tr><td>Πάγια χρέωση</td><td class="num">5,00</td></tr>
    <tr><td>Χρεώσεις δικτύου</td><td class="num">12,80</td></tr>
    <tr><td>Υπηρεσίες κοινής ωφέλειας</td><td class="num">4,10</td></tr>
    <tr><td>ΦΠΑ 6%</td><td class="num">4,39</td></tr>
    <tr><td>Δημοτικά τέλη Δήμου Αθηναίων</td><td class="num">9,81</td></tr>
    <tr><td><b>Σύνολο</b></td><td class="num"><b>87,40</b></td></tr>
  </table>
  <h1 style="margin-top:8mm">Ενδείξεις μετρητή</h1>
  <table>
    <tr><th>Ημερομηνία</th><th>Ένδειξη</th><th>Είδος</th></tr>
    <tr><td>30/09/2026</td><td>10.214</td><td>Πραγματική</td></tr>
    <tr><td>30/11/2026</td><td>10.626</td><td>Πραγματική</td></tr>
  </table>
  {FOOTER}
</div>
</body></html>"""


def sample_2():
    """Printed, then turned into page images: one labelled address, holder block top-left."""
    return f"""<!DOCTYPE html><html lang="el"><head><meta charset="utf-8"><style>{STYLE}
.bar {{ background: #2f6b3a; color: #fff; padding: 4mm 6mm; font-size: 16pt; font-weight: bold; margin: -14mm -14mm 6mm; }}
.top {{ display: flex; justify-content: space-between; gap: 8mm; }}
.holder {{ width: 110mm; border: 1.5px solid #2f6b3a; padding: 3mm 4mm; font-size: 10.5pt; line-height: 1.6; }}
.holder b {{ display: inline-block; width: 42mm; font-weight: normal; color: #444; }}
.pay {{ width: 55mm; border: 1px dashed #777; padding: 3mm; font-size: 9pt; text-align: center; }}
.grid {{ display: grid; grid-template-columns: repeat(8, 4mm); gap: 1mm; justify-content: center; margin: 2mm 0; }}
.grid i {{ width: 4mm; height: 4mm; background: #222; }} .grid i:nth-child(3n) {{ background: #fff; }}
.chart {{ display: flex; align-items: flex-end; gap: 4mm; height: 45mm; border-bottom: 1px solid #555; margin: 4mm 10mm 2mm; }}
.chart div {{ flex: 1; background: #8fbf96; }}
h2 {{ font-size: 12pt; color: #2f6b3a; border-bottom: 1px solid #2f6b3a; margin: 8mm 0 3mm; }}
</style></head><body>
<div class="page">{WATERMARK}
  <div class="bar">ΗΛΕΚΤΡΟ-ΔΕΙΓΜΑ <span style="font-size:9pt;font-weight:normal">(φανταστικός πάροχος)</span></div>
  <div class="top">
    <div class="holder">
      <b>Ονοματεπώνυμο:</b> ΥΠΟΘΕΤΙΚΗ ΜΑΡΙΑ-ΕΛΕΝΗ<br>
      <b>Διεύθυνση ακινήτου:</b> ΔΟΚΙΜΗΣ 7<br>
      <b>Τ.Κ. / Περιοχή:</b> 546 30 ΘΕΣΣΑΛΟΝΙΚΗ<br>
      <b>Αρ. Παροχής:</b> 2 98765432-10 7<br>
      <b>Αρ. Συμβολαίου:</b> 7000123456
    </div>
    <div class="pay">Πληρωμή με κωδικό<div class="grid">{'<i></i>' * 48}</div>RF11 2222 3333 4444 55<br><b>Ποσό: 64,15 €</b></div>
  </div>
  <h2>Η κατανάλωσή σας (kWh)</h2>
  <div class="chart"><div style="height:60%"></div><div style="height:72%"></div><div style="height:55%"></div>
    <div style="height:80%"></div><div style="height:66%"></div><div style="height:48%"></div></div>
  <p class="small" style="text-align:center">Ιούν · Ιούλ · Αύγ · Σεπ · Οκτ · Νοε 2026</p>
  <h2>Σύνοψη λογαριασμού</h2>
  <table>
    <tr><td>Αριθμός τιμολογίου</td><td>ΗΔ-000777</td><td>Έκδοση</td><td>01/12/2026</td></tr>
    <tr><td>Περίοδος</td><td>01/11/2026 - 30/11/2026</td><td>Λήξη</td><td>22/12/2026</td></tr>
    <tr><td>Κατανάλωση</td><td>298 kWh</td><td>Σύνολο</td><td><b>64,15 €</b></td></tr>
  </table>
  {FOOTER}
</div>
<div class="page">{WATERMARK}
  <h2 style="margin-top:0">Αναλυτικές χρεώσεις</h2>
  <table>
    <tr><td>Ενέργεια (298 kWh)</td><td class="num">38,74</td></tr>
    <tr><td>Πάγιο</td><td class="num">4,00</td></tr>
    <tr><td>Δίκτυο και ΥΚΩ</td><td class="num">11,20</td></tr>
    <tr><td>ΦΠΑ</td><td class="num">3,23</td></tr>
    <tr><td>Δημοτικά τέλη Δήμου Θεσσαλονίκης</td><td class="num">6,98</td></tr>
    <tr><td><b>Πληρωτέο</b></td><td class="num"><b>64,15</b></td></tr>
  </table>
  <p class="small" style="margin-top:8mm">Για βλάβες επικοινωνήστε με τον διαχειριστή του δικτύου.</p>
  {FOOTER}
</div>
</body></html>"""


def print_pdf(html, target, work):
    page = Path(work) / (target.stem + ".html")
    page.write_text(html, encoding="utf-8")
    subprocess.run([CHROME, "--headless=new", "--disable-gpu", "--no-pdf-header-footer",
                    f"--print-to-pdf={target}", page.as_uri()], check=True, capture_output=True)


def as_scan(text_pdf, target, work):
    """Each page rendered to an image, then printed again: a PDF with no text layer, like a scan."""
    images = []
    for index, page in enumerate(pdfium.PdfDocument(str(text_pdf))):
        image = page.render(scale=SCAN_DPI / 72).to_numpy()
        path = Path(work) / f"scan-{index}.png"
        cv2.imwrite(str(path), cv2.cvtColor(image, cv2.COLOR_BGRA2BGR) if image.shape[2] == 4 else image)
        images.append(path)
    html = "".join(f'<img src="{path.as_uri()}" style="display:block;width:210mm;height:297mm">' for path in images)
    print_pdf(f'<!DOCTYPE html><html><head><style>@page {{ size: A4; margin: 0; }} body {{ margin: 0; }}</style>'
              f'</head><body>{html}</body></html>', target, work)


if __name__ == "__main__":
    SAMPLES.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory() as work:
        print_pdf(sample_1(), SAMPLES / "sample_1.pdf", work)
        text = Path(work) / "sample_2-text.pdf"
        print_pdf(sample_2(), text, work)
        as_scan(text, SAMPLES / "sample_2.pdf", work)
    print("Wrote samples/sample_1.pdf and samples/sample_2.pdf")
