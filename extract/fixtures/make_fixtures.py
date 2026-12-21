"""Builds the extractor test fixtures in src/test/resources/fixtures.

Run from the repository root:  python extract/fixtures/make_fixtures.py
Needs Pillow (for the scanned pages). The files are small, written by hand
to the PDF and Office Open XML formats, so every byte in them is known.
"""
import io
import os
import zipfile

from PIL import Image, ImageDraw

OUT = os.path.join(os.path.dirname(__file__), "..", "src", "test", "resources", "fixtures")
FIXED_ZIP_TIME = (2024, 11, 2, 10, 15, 30)


# ---- PDF -------------------------------------------------------------------

def pdf_escape(text):
    return text.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")


def text_stream(lines):
    """lines: strings in 12 pt, or (text, size) pairs for larger type."""
    ops = ["BT", "72 760 Td"]
    current = None
    for line in lines:
        text, size = line if isinstance(line, tuple) else (line, 12)
        if size != current:
            ops += ["/F1 %d Tf" % size, "%d TL" % (size + 2)]
            current = size
        ops.append("(%s) Tj T*" % pdf_escape(text))
    ops.append("ET")
    return "\n".join(ops).encode("latin-1")


def scan_jpeg(lines):
    img = Image.new("L", (850, 1100), 255)
    draw = ImageDraw.Draw(img)
    y = 80
    for line in lines:
        draw.text((80, y), line, fill=0)
        y += 30
    buf = io.BytesIO()
    img.save(buf, "JPEG", quality=60)
    return img.size, buf.getvalue()


def write_pdf(path, pages, title=None):
    """pages: list of ("text", [lines]) or ("scan", [lines])."""
    objects = []  # index i holds object i+1

    def add(body):
        objects.append(body)
        return len(objects)

    catalog = add(None)
    pages_obj = add(None)
    font = add(b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>")
    kids = []
    for kind, lines in pages:
        if kind == "text":
            data = text_stream(lines)
            content = add(b"<< /Length %d >>\nstream\n" % len(data) + data + b"\nendstream")
            resources = b"<< /Font << /F1 %d 0 R >> >>" % font
        else:
            (w, h), jpeg = scan_jpeg(lines)
            image = add(
                b"<< /Type /XObject /Subtype /Image /Width %d /Height %d /ColorSpace /DeviceGray "
                b"/BitsPerComponent 8 /Filter /DCTDecode /Length %d >>\nstream\n" % (w, h, len(jpeg))
                + jpeg + b"\nendstream"
            )
            data = b"q 612 0 0 792 0 0 cm /Im1 Do Q"
            content = add(b"<< /Length %d >>\nstream\n" % len(data) + data + b"\nendstream")
            resources = b"<< /XObject << /Im1 %d 0 R >> >>" % image
        kids.append(add(
            b"<< /Type /Page /Parent %d 0 R /MediaBox [0 0 612 792] /Resources %s /Contents %d 0 R >>"
            % (pages_obj, resources, content)
        ))
    objects[catalog - 1] = b"<< /Type /Catalog /Pages %d 0 R >>" % pages_obj
    objects[pages_obj - 1] = b"<< /Type /Pages /Kids [%s] /Count %d >>" % (
        b" ".join(b"%d 0 R" % k for k in kids), len(kids))
    info = add(b"<< /Title (%s) /Producer (Tidyfox fixtures) >>" % pdf_escape(title).encode("latin-1")) if title else None

    out = io.BytesIO()
    out.write(b"%PDF-1.4\n%\xe2\xe3\xcf\xd3\n")
    offsets = []
    for i, body in enumerate(objects, start=1):
        offsets.append(out.tell())
        out.write(b"%d 0 obj\n" % i + body + b"\nendobj\n")
    xref = out.tell()
    out.write(b"xref\n0 %d\n0000000000 65535 f \n" % (len(objects) + 1))
    for off in offsets:
        out.write(b"%010d 00000 n \n" % off)
    trailer = b"<< /Size %d /Root %d 0 R" % (len(objects) + 1, catalog)
    if info:
        trailer += b" /Info %d 0 R" % info
    out.write(b"trailer\n" + trailer + b" >>\nstartxref\n%d\n%%%%EOF\n" % xref)
    with open(path, "wb") as f:
        f.write(out.getvalue())


HEADER = "Tidyfox Institute of Technology"


def page(n, total, body):
    return ("text", [HEADER, ""] + body + ["", "Page %d of %d" % (n, total)])


TEXT_PAGES = [
    page(1, 3, [
        "Database Management Systems",
        "Unit 2: Normalization",
        "First normal form removes repeating groups. Each table cell",
        "holds a single value. Functional dependencies de-",
        "scribe how attributes depend on keys.",
    ]),
    page(2, 3, [
        "Second normal form",
        "A relation is in 2NF when it is in 1NF and every non-key",
        "attribute depends on the whole candidate key.",
    ]),
    page(3, 3, [
        "Third normal form",
        "Transitive dependencies are removed, so non-key attributes",
        "depend only on the key. BCNF is a stricter version of 3NF.",
    ]),
]

# A first page whose title is set in large type, wrapped over two lines, and no title property.
HEADING_PAGES = [
    ("text", [HEADER, ("Operating Systems", 24), ("Process Scheduling", 24), "",
              "A scheduler picks the next process to run on the CPU.",
              "Round robin gives each process a fixed time slice."]),
    ("text", ["Shortest job first minimises the average waiting time."]),
]

SCAN_LINES = ["Operating Systems - Unit 4", "Page replacement: FIFO, LRU, Optimal", "Belady's anomaly"]


# ---- Office ------------------------------------------------------------------

A = "http://schemas.openxmlformats.org/drawingml/2006/main"
P = "http://schemas.openxmlformats.org/presentationml/2006/main"
R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
MC = "http://schemas.openxmlformats.org/markup-compatibility/2006"
PKG_RELS = "http://schemas.openxmlformats.org/package/2006/relationships"
REL_SLIDE = "http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide"
REL_NOTES = "http://schemas.openxmlformats.org/officeDocument/2006/relationships/notesSlide"


def write_zip(path, parts):
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as z:
        for name, data in parts.items():
            info = zipfile.ZipInfo(name, FIXED_ZIP_TIME)
            info.compress_type = zipfile.ZIP_DEFLATED
            z.writestr(info, data)


def shape(ph_type, paragraphs, field=None):
    ph = '<p:ph type="%s"/>' % ph_type if ph_type else ""
    paras = "".join('<a:p><a:r><a:t>%s</a:t></a:r></a:p>' % p for p in paragraphs)
    if field:
        paras += '<a:p><a:fld id="{1}" type="slidenum"><a:t>%s</a:t></a:fld></a:p>' % field
    return ('<p:sp><p:nvSpPr><p:cNvPr id="2" name="s"/><p:cNvSpPr/><p:nvPr>%s</p:nvPr></p:nvSpPr>'
            '<p:txBody><a:bodyPr/>%s</p:txBody></p:sp>' % (ph, paras))


def slide(shapes, root="p:sld"):
    return ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
            '<%s xmlns:a="%s" xmlns:p="%s" xmlns:r="%s"><p:cSld><p:spTree>%s</p:spTree></p:cSld></%s>'
            % (root, A, P, R, "".join(shapes), root.split(" ")[0]))


def rels(items):
    body = "".join('<Relationship Id="%s" Type="%s" Target="%s"/>' % i for i in items)
    return '<?xml version="1.0" encoding="UTF-8"?><Relationships xmlns="%s">%s</Relationships>' % (PKG_RELS, body)


def write_pptx(path):
    # The file numbering (slide1, slide2) is the reverse of the order the
    # presentation lists: the extractor must follow the list.
    write_zip(path, {
        "[Content_Types].xml": '<?xml version="1.0"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"/>',
        "ppt/presentation.xml": (
            '<?xml version="1.0"?><p:presentation xmlns:p="%s" xmlns:r="%s">'
            '<p:sldIdLst><p:sldId id="256" r:id="rId3"/><p:sldId id="257" r:id="rId2"/></p:sldIdLst></p:presentation>' % (P, R)),
        "ppt/_rels/presentation.xml.rels": rels([("rId2", REL_SLIDE, "slides/slide1.xml"), ("rId3", REL_SLIDE, "slides/slide2.xml")]),
        "ppt/slides/slide2.xml": slide([
            shape("ctrTitle", ["Computer Networks"]),
            shape("subTitle", ["Unit 3: The transport layer"]),
        ]),
        "ppt/slides/slide1.xml": slide([
            shape("title", ["TCP congestion control"]),
            shape(None, ["Slow start doubles the window each round trip", "Congestion avoidance grows it by one segment"]),
        ]),
        "ppt/slides/_rels/slide1.xml.rels": rels([("rId9", REL_NOTES, "../notesSlides/notesSlide1.xml")]),
        "ppt/notesSlides/notesSlide1.xml": slide([
            shape("sldImg", []),
            shape("body", ["Mention the sawtooth graph in the exam"]),
            shape("sldNum", [], field="2"),
        ], root="p:notes"),
        "ppt/media/image1.png": b"\x89PNG not really an image",
    })


def run(text):
    return '<w:r><w:t xml:space="preserve">%s</w:t></w:r>' % text


def para(*runs, style=None):
    ppr = '<w:pPr><w:pStyle w:val="%s"/></w:pPr>' % style if style else ""
    return "<w:p>%s%s</w:p>" % (ppr, "".join(runs))


def write_docx(path):
    body = "".join([
        para(run("Software Engineering Lab Record"), style="Title"),
        para(run("Experiment 1"), style="Heading1"),
        # A word split across runs, as Word often stores it.
        para(run("Func"), run("tional requirements describe what"), run(" the system does.")),
        para(run("Name:"), "<w:r><w:tab/></w:r>", run("Roll no:")),
        # Word writes text boxes twice: the modern version and a fallback. Only one may count.
        para('<w:r><mc:AlternateContent><mc:Choice Requires="wps"><w:drawing><w:txbxContent>'
             + para(run("Text box note")) + '</w:txbxContent></w:drawing></mc:Choice><mc:Fallback><w:pict><w:txbxContent>'
             + para(run("Text box note")) + '</w:txbxContent></w:pict></mc:Fallback></mc:AlternateContent></w:r>'),
        para('<w:r><w:delText>deleted words</w:delText></w:r>', run("Kept words")),
        para('<w:r><w:br w:type="page"/></w:r>'),
        para(run("Experiment 2"), style="Heading1"),
        "<w:tbl><w:tr><w:tc>" + para(run("Test case")) + "</w:tc><w:tc>" + para(run("Expected result")) + "</w:tc></w:tr></w:tbl>",
    ])
    write_zip(path, {
        "[Content_Types].xml": '<?xml version="1.0"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"/>',
        "word/document.xml": '<?xml version="1.0" encoding="UTF-8"?><w:document xmlns:w="%s" xmlns:mc="%s"><w:body>%s</w:body></w:document>' % (W, MC, body),
        "docProps/core.xml": (
            '<?xml version="1.0"?><cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" '
            'xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>Document1</dc:title></cp:coreProperties>'),
    })


def main():
    os.makedirs(OUT, exist_ok=True)
    write_pdf(os.path.join(OUT, "text.pdf"), TEXT_PAGES, title="Database Normalization Notes")
    write_pdf(os.path.join(OUT, "scanned.pdf"), [("scan", SCAN_LINES), ("scan", ["Thrashing and working sets"])])
    write_pdf(os.path.join(OUT, "mixed.pdf"), [TEXT_PAGES[0], ("scan", SCAN_LINES)], title="Microsoft Word - notes.docx")
    write_pdf(os.path.join(OUT, "heading.pdf"), HEADING_PAGES)
    write_pptx(os.path.join(OUT, "slides.pptx"))
    write_docx(os.path.join(OUT, "lab.docx"))
    with open(os.path.join(OUT, "notes.md"), "wb") as f:
        # UTF-8 with a byte-order mark; the Hindi heading is stored decomposed-safe (already NFC).
        f.write("\ufeff# DBMS revision\n\nनॉर्मलाइज़ेशन means removing redundancy.\n\fSecond page after a form feed.\n".encode("utf-8"))
    print("Fixtures written to", os.path.abspath(OUT))


if __name__ == "__main__":
    main()
