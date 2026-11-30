"""Word / Google Docs version of the report: report/Group4_BLE_Count_Report.docx

Builds the PDF report first (build_report.py fills in the tables), then converts the same
report/report.html into a .docx with the same text, tables and figures, laid out so that Google Docs
imports it cleanly: A4, title block in one column, body in two columns, PNG figures (Google Docs cannot
show SVG), fixed table widths, plain capitals instead of small caps.

Usage (from the project folder):

    .venv\\Scripts\\python report\\build_docx.py

To edit in Google Docs: upload the .docx to Google Drive, then Open with > Google Docs. From then on the
Google Doc is your working copy; export the final PDF from it (File > Download > PDF).
"""

from __future__ import annotations

import re
import subprocess
import sys
import tempfile
from html.parser import HTMLParser
from pathlib import Path

from docx import Document
from docx.enum.section import WD_SECTION
from docx.enum.table import WD_CELL_VERTICAL_ALIGNMENT, WD_TABLE_ALIGNMENT
from docx.enum.text import WD_ALIGN_PARAGRAPH, WD_COLOR_INDEX
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Inches, Mm, Pt, RGBColor, Twips

HERE = Path(__file__).resolve().parent
HTML_IN = HERE / "report.html"
DOCX_OUT = HERE / "Group4_BLE_Count_Report.docx"
FIGURES = HERE / "figures"

BODY_FONT = "Times New Roman"
MONO_FONT = "Courier New"  # available in both Word and Google Docs
BODY_PT, CAPTION_PT, TABLE_PT, REF_PT, ABSTRACT_PT = 10, 8, 8, 8, 9

# A4 with 15 mm side margins and a 6 mm gap between the two columns, in twips (1/1440 inch).
PAGE_W, MARGIN_SIDE, COL_GAP = Mm(210), Mm(15), Mm(6)
COL_W_TWIPS = int((PAGE_W - 2 * MARGIN_SIDE - COL_GAP) / 635)  # EMU -> twips
FIG_WIDTH = Inches(3.3)

# Column widths (twips) for the three tables; each list sums to the column width.
TABLE_WIDTHS = {
    "counts": [800, 980, 900, 560, 880, 880],
    "detect": [1880, 780, 780, 780, 780],
    "pkg": [1600, 3600],
}

VOID_TAGS = {"br", "wbr", "img", "meta", "link", "hr", "input", "source"}


# --------------------------------------------------------------------------------------------
# A tiny HTML tree (the report HTML is our own, regular and well-formed)
# --------------------------------------------------------------------------------------------

class Node:
    def __init__(self, tag: str, attrs: list[tuple[str, str | None]]):
        self.tag = tag
        self.attrs = {k: (v or "") for k, v in attrs}
        self.children: list[Node | str] = []

    @property
    def classes(self) -> list[str]:
        return self.attrs.get("class", "").split()

    def find(self, tag: str, cls: str | None = None) -> "Node | None":
        for ch in self.children:
            if isinstance(ch, Node):
                if ch.tag == tag and (cls is None or cls in ch.classes):
                    return ch
                hit = ch.find(tag, cls)
                if hit:
                    return hit
        return None

    def elements(self) -> list["Node"]:
        return [c for c in self.children if isinstance(c, Node)]

    def text(self) -> str:
        return "".join(c if isinstance(c, str) else c.text() for c in self.children)


class TreeBuilder(HTMLParser):
    def __init__(self) -> None:
        super().__init__(convert_charrefs=True)
        self.root = Node("root", [])
        self.stack = [self.root]

    def handle_starttag(self, tag, attrs):
        node = Node(tag, attrs)
        self.stack[-1].children.append(node)
        if tag not in VOID_TAGS:
            self.stack.append(node)

    def handle_startendtag(self, tag, attrs):
        self.stack[-1].children.append(Node(tag, attrs))

    def handle_endtag(self, tag):
        for i in range(len(self.stack) - 1, 0, -1):
            if self.stack[i].tag == tag:
                del self.stack[i:]
                return

    def handle_data(self, data):
        self.stack[-1].children.append(data)


# --------------------------------------------------------------------------------------------
# Inline text: HTML whitespace rules, italics, monospace, superscript, placeholders
# --------------------------------------------------------------------------------------------

class Inline:
    """Writes the inline content of one HTML element into one docx paragraph."""

    def __init__(self, paragraph, size: float):
        self.p = paragraph
        self.size = size
        self.last_run = None
        self.ends_with_space = True  # so leading spaces of the block are dropped

    def add(self, node: Node, fmt: dict | None = None) -> "Inline":
        fmt = fmt or {}
        for ch in node.children:
            if isinstance(ch, str):
                self._text(ch, fmt)
                continue
            f = dict(fmt)
            cls = ch.classes
            if ch.tag in ("em", "i"):
                f["italic"] = True
            elif ch.tag in ("b", "strong"):
                f["bold"] = True
            elif ch.tag == "sup":
                f["sup"] = True
            elif ch.tag == "code" or "api" in cls or "src" in cls:
                f["mono"] = True
            elif "ph" in cls:
                f["placeholder"] = True
            elif ch.tag == "br":
                (self.last_run or self.p.add_run()).add_break()
                self.ends_with_space = True
                continue
            elif ch.tag == "wbr":
                self._run("​", fmt)  # zero-width space: lets long API names break at . and _
                continue
            self.add(ch, f)
        return self

    def finish(self) -> None:
        if self.last_run is not None and self.last_run.text.endswith(" "):
            self.last_run.text = self.last_run.text.rstrip(" ")

    def _text(self, s: str, fmt: dict) -> None:
        s = re.sub(r"[ \t\r\n]+", " ", s)  # not \s: that would also collapse &nbsp;
        if self.ends_with_space:
            s = s.lstrip(" ")
        if s:
            self._run(s, fmt)
            self.ends_with_space = s.endswith(" ")

    def _run(self, s: str, fmt: dict) -> None:
        run = self.p.add_run(s)
        mono = fmt.get("mono")
        set_font(run, MONO_FONT if mono else BODY_FONT, self.size - (1.3 if mono else 0))
        if fmt.get("italic"):
            run.italic = True
        if fmt.get("bold"):
            run.bold = True
        if fmt.get("sup"):
            run.font.superscript = True
        if fmt.get("placeholder"):
            run.bold = True
            run.font.color.rgb = RGBColor(0xB3, 0x26, 0x1E)
            run.font.highlight_color = WD_COLOR_INDEX.YELLOW
        self.last_run = run


def set_font(run, name: str, size: float) -> None:
    run.font.name = name
    run.font.size = Pt(size)
    rfonts = run._element.get_or_add_rPr().get_or_add_rFonts()
    rfonts.set(qn("w:eastAsia"), name)
    rfonts.set(qn("w:cs"), name)


def fill(paragraph, node: Node, size: float, fmt: dict | None = None) -> None:
    Inline(paragraph, size).add(node, fmt).finish()


def para_format(p, *, align=WD_ALIGN_PARAGRAPH.JUSTIFY, before=0.0, after=0.0, indent=None,
                keep_next=False):
    pf = p.paragraph_format
    p.alignment = align
    pf.space_before = Pt(before)
    pf.space_after = Pt(after)
    pf.line_spacing = 1.0
    if indent is not None:
        pf.first_line_indent = indent
    pf.keep_with_next = keep_next
    return p


# --------------------------------------------------------------------------------------------
# Tables
# --------------------------------------------------------------------------------------------

def _tc_border(tc, edge: str, size_eighths: int, color: str = "000000") -> None:
    tc_pr = tc.get_or_add_tcPr()
    borders = tc_pr.find(qn("w:tcBorders"))
    if borders is None:
        borders = OxmlElement("w:tcBorders")
        # schema order: tcBorders comes before shd / noWrap / tcMar / textDirection / tcFitText / vAlign
        later = [tc_pr.find(qn(f"w:{t}")) for t in ("shd", "noWrap", "tcMar", "textDirection",
                                                     "tcFitText", "vAlign", "hideMark")]
        later = [e for e in later if e is not None]
        if later:
            later[0].addprevious(borders)
        else:
            tc_pr.append(borders)
    el = borders.find(qn(f"w:{edge}"))
    if el is None:
        el = OxmlElement(f"w:{edge}")
        borders.append(el)
    el.set(qn("w:val"), "single")
    el.set(qn("w:sz"), str(size_eighths))
    el.set(qn("w:space"), "0")
    el.set(qn("w:color"), color)


def _row_border(row, edge: str, size_eighths: int, color: str = "000000") -> None:
    for tc in row._tr.tc_lst:
        _tc_border(tc, edge, size_eighths, color)


def _table_setup(table, widths: list[int]) -> None:
    table.autofit = False  # fixed layout
    table.alignment = WD_TABLE_ALIGNMENT.CENTER
    tbl_pr = table._tbl.tblPr
    tbl_w = tbl_pr.find(qn("w:tblW"))
    tbl_w.set(qn("w:w"), str(sum(widths)))
    tbl_w.set(qn("w:type"), "dxa")
    margins = OxmlElement("w:tblCellMar")
    for side, w in (("top", 15), ("left", 60), ("bottom", 15), ("right", 60)):
        el = OxmlElement(f"w:{side}")
        el.set(qn("w:w"), str(w))
        el.set(qn("w:type"), "dxa")
        margins.append(el)
    look = tbl_pr.find(qn("w:tblLook"))
    if look is not None:
        look.addprevious(margins)
    else:
        tbl_pr.append(margins)
    for i, w in enumerate(widths):
        table.columns[i].width = Twips(w)
        for cell in table.columns[i].cells:
            cell.width = Twips(w)


def add_table(doc, html_table: Node, kind: str) -> None:
    head = [tr for sec in html_table.elements() if sec.tag == "thead" for tr in sec.elements()]
    body = [tr for sec in html_table.elements() if sec.tag == "tbody" for tr in sec.elements()]
    rows = head + body
    widths = TABLE_WIDTHS[kind]
    n_cols = len(widths)

    # Place every HTML cell on a grid, honouring colspan / rowspan.
    taken: set[tuple[int, int]] = set()
    placed = []
    for r, tr in enumerate(rows):
        c = 0
        for cell in tr.elements():
            if cell.tag not in ("td", "th"):
                continue
            while (r, c) in taken:
                c += 1
            cs, rs = int(cell.attrs.get("colspan") or 1), int(cell.attrs.get("rowspan") or 1)
            for dr in range(rs):
                for dc in range(cs):
                    taken.add((r + dr, c + dc))
            placed.append((r, c, rs, cs, cell, tr))
            c += cs

    table = doc.add_table(rows=len(rows), cols=n_cols)
    _table_setup(table, widths)
    for r, c, rs, cs, cell, tr in placed:
        target = table.cell(r, c)
        if rs > 1 or cs > 1:
            target = target.merge(table.cell(r + rs - 1, c + cs - 1))
        p = target.paragraphs[0]
        is_head = r < len(head)
        left = (kind == "pkg" or "group" in tr.classes or "metric" in cell.classes)
        para_format(p, align=WD_ALIGN_PARAGRAPH.LEFT if left else WD_ALIGN_PARAGRAPH.CENTER)
        fmt = {}
        if cell.tag == "th" or "group" in tr.classes:
            fmt["italic"] = True
        if "pooled" in tr.classes:
            fmt["bold"] = True
        if kind == "pkg" and c == 0 and not is_head:
            fmt["mono"] = True
        fill(p, cell, TABLE_PT, fmt)
        target.vertical_alignment = WD_CELL_VERTICAL_ALIGNMENT.CENTER if is_head else WD_CELL_VERTICAL_ALIGNMENT.TOP

    # Rules in the style of a scientific paper: heavy top and bottom, light under the header.
    _row_border(table.rows[0], "top", 8)
    if head:
        _row_border(table.rows[len(head) - 1], "bottom", 4)
        if len(head) > 1:  # thin rule under the spanning "After 10 s" header
            for tc in table.rows[0]._tr.tc_lst:
                if tc.tcPr is not None and tc.tcPr.find(qn("w:gridSpan")) is not None:
                    _tc_border(tc, "bottom", 2, "666666")
    _row_border(table.rows[-1], "bottom", 8)
    for i, tr in enumerate(rows):
        if "pooled" in tr.classes:
            _row_border(table.rows[i], "top", 2, "888888")
        if kind == "pkg" and i >= len(head) and i < len(rows) - 1:
            _row_border(table.rows[i], "bottom", 2, "BBBBBB")


# --------------------------------------------------------------------------------------------
# Figures
# --------------------------------------------------------------------------------------------

def render_svg_to_png(svg: Path, png: Path, width_px: int = 1120) -> None:
    """Hand-made SVGs (the block diagram) are rendered to PNG with headless Chrome."""
    from build_report import find_chrome
    w, h = map(float, re.search(r'viewBox="0 0 ([\d.]+) ([\d.]+)"', svg.read_text(encoding="utf-8")).groups())
    height = round(width_px * h / w)
    with tempfile.TemporaryDirectory() as profile:
        subprocess.run([find_chrome(), "--headless=new", "--disable-gpu", "--hide-scrollbars",
                        f"--user-data-dir={profile}", f"--screenshot={png}",
                        f"--window-size={width_px},{height}", "--default-background-color=ffffffff",
                        svg.as_uri()], check=True, capture_output=True, timeout=120)


def figure_png(src: str) -> Path:
    png = FIGURES / (Path(src).stem + ".png")
    if not png.exists():
        sys.exit(f"Missing {png}: run report/make_report_figures.py first.")
    return png


# --------------------------------------------------------------------------------------------
# Document
# --------------------------------------------------------------------------------------------

def setup_document() -> Document:
    doc = Document()
    normal = doc.styles["Normal"]
    normal.font.name = BODY_FONT
    normal.font.size = Pt(BODY_PT)
    rfonts = normal.element.get_or_add_rPr().get_or_add_rFonts()
    for attr in ("w:eastAsia", "w:cs"):
        rfonts.set(qn(attr), BODY_FONT)
    normal.paragraph_format.space_before = Pt(0)
    normal.paragraph_format.space_after = Pt(0)
    normal.paragraph_format.line_spacing = 1.0

    # Heading 1 / 2 keep Google Docs' outline (left sidebar) working; restyle them to look like the PDF.
    for name, italic in (("Heading 1", False), ("Heading 2", True)):
        st = doc.styles[name]
        st.font.name = BODY_FONT
        st.font.size = Pt(BODY_PT)
        st.font.bold = False
        st.font.italic = italic
        st.font.color.rgb = RGBColor(0, 0, 0)
        rf = st.element.get_or_add_rPr().get_or_add_rFonts()
        for attr in list(rf.attrib):
            if attr.endswith("Theme") or attr.endswith("theme"):
                del rf.attrib[attr]
        for attr in ("w:ascii", "w:hAnsi", "w:eastAsia", "w:cs"):
            rf.set(qn(attr), BODY_FONT)

    sec = doc.sections[0]
    sec.page_width, sec.page_height = PAGE_W, Mm(297)
    sec.left_margin = sec.right_margin = MARGIN_SIDE
    sec.top_margin, sec.bottom_margin = Mm(16), Mm(16)
    sec.footer_distance = Mm(8)

    footer = para_format(sec.footer.paragraphs[0], align=WD_ALIGN_PARAGRAPH.CENTER)
    for kind, text in (("begin", None), ("instr", "PAGE"), ("separate", None), ("text", "1"), ("end", None)):
        run = footer.add_run()
        set_font(run, BODY_FONT, 8)
        if kind == "instr":
            el = OxmlElement("w:instrText")
            el.set(qn("xml:space"), "preserve")
            el.text = text
        elif kind == "text":
            run.text = text
            continue
        else:
            el = OxmlElement("w:fldChar")
            el.set(qn("w:fldCharType"), kind)
        run._r.append(el)

    doc.core_properties.title = "Counting Two Known BLE Advertisers on Android"
    doc.core_properties.author = "CS4473 Group 4"
    return doc


def set_columns(section, n: int) -> None:
    cols = section._sectPr.find(qn("w:cols"))
    if cols is None:
        cols = OxmlElement("w:cols")
        grid = section._sectPr.find(qn("w:docGrid"))
        (grid.addprevious(cols) if grid is not None else section._sectPr.append(cols))
    cols.set(qn("w:num"), str(n))
    cols.set(qn("w:space"), str(int(COL_GAP / 635)))


def add_header_block(doc, header: Node, abstract: Node) -> None:
    for el in header.elements():
        p = doc.add_paragraph()
        if el.tag == "h1":
            para_format(p, align=WD_ALIGN_PARAGRAPH.CENTER, after=5)
            fill(p, el, 17)
        elif "authors" in el.classes:
            para_format(p, align=WD_ALIGN_PARAGRAPH.CENTER)
            fill(p, el, 10.5)
        else:
            para_format(p, align=WD_ALIGN_PARAGRAPH.CENTER, after=10)
            fill(p, el, 9, {"italic": True})
    p = para_format(doc.add_paragraph(), after=8)
    fill(p, abstract, ABSTRACT_PT, {"bold": True})


def add_body(doc, main: Node) -> None:
    prev = None
    for el in main.elements():
        tag, cls = el.tag, el.classes
        if tag == "h2":
            p = para_format(doc.add_paragraph(style="Heading 1"), align=WD_ALIGN_PARAGRAPH.CENTER,
                            before=8, after=3, keep_next=True)
            fill(p, el, BODY_PT)
            for run in p.runs:
                run.text = run.text.upper()
        elif tag == "h3":
            p = para_format(doc.add_paragraph(style="Heading 2"), align=WD_ALIGN_PARAGRAPH.LEFT,
                            before=5, after=1, keep_next=True)
            fill(p, el, BODY_PT, {"italic": True})
        elif tag == "p":
            no_indent = "noindent" in cls or prev in ("h2", "h3", "figure", "table", "tblock")
            left = "text-align: left" in el.attrs.get("style", "")
            p = para_format(doc.add_paragraph(),
                            align=WD_ALIGN_PARAGRAPH.LEFT if left else WD_ALIGN_PARAGRAPH.JUSTIFY,
                            before=4 if prev in ("table", "tblock") else 0,
                            indent=None if no_indent else Pt(10))
            fill(p, el, 9 if "small" in cls else BODY_PT)
        elif tag == "figure":
            img, cap = el.find("img"), el.find("figcaption")
            p = para_format(doc.add_paragraph(), align=WD_ALIGN_PARAGRAPH.CENTER, before=6, keep_next=True)
            p.add_run().add_picture(str(figure_png(img.attrs["src"])), width=FIG_WIDTH)
            c = para_format(doc.add_paragraph(), align=WD_ALIGN_PARAGRAPH.LEFT, before=2, after=7)
            fill(c, cap, CAPTION_PT)
        elif tag == "div" and "tblock" in cls:
            cap, table = el.find("p", "tcap"), el.find("table")
            label = " ".join(s.strip() for s in cap.children if isinstance(s, str)).strip()
            p = para_format(doc.add_paragraph(), align=WD_ALIGN_PARAGRAPH.CENTER, before=6, keep_next=True)
            run = p.add_run(label.upper())
            set_font(run, BODY_FONT, CAPTION_PT)
            desc = para_format(doc.add_paragraph(), align=WD_ALIGN_PARAGRAPH.CENTER, after=3, keep_next=True)
            fill(desc, cap.find("span"), CAPTION_PT)
            add_table(doc, table, "detect" if "detect" in table.classes else "counts")
            tag = "tblock"
        elif tag == "table":
            add_table(doc, el, "pkg" if "pkg" in cls else "counts")
        elif tag == "ul":
            for li in el.elements():
                p = para_format(doc.add_paragraph(style="List Bullet"), after=1)
                fill(p, li, BODY_PT)
        elif tag == "ol":
            for n, li in enumerate(el.elements(), start=1):
                p = para_format(doc.add_paragraph(), align=WD_ALIGN_PARAGRAPH.LEFT, after=1.5)
                p.paragraph_format.left_indent = Inches(0.27)
                p.paragraph_format.first_line_indent = Inches(-0.27)
                p.paragraph_format.tab_stops.add_tab_stop(Inches(0.27))
                run = p.add_run(f"[{n}]\t")
                set_font(run, BODY_FONT, REF_PT)
                fill(p, li, REF_PT)
        prev = tag


def main() -> None:
    sys.path.insert(0, str(HERE))
    import build_report
    build_report.main()  # figures (SVG + PNG), tables, report.html and the PDF

    render_svg_to_png(HERE / "fig1_block_diagram.svg", FIGURES / "fig1_block_diagram.png")

    builder = TreeBuilder()
    builder.feed(HTML_IN.read_text(encoding="utf-8"))
    body = builder.root.find("body")
    header, abstract, main_el = body.find("header"), body.find("p", "abstract"), body.find("main")

    doc = setup_document()
    add_header_block(doc, header, abstract)
    two_col = doc.add_section(WD_SECTION.CONTINUOUS)
    # The section break sits in an empty paragraph after the abstract: keep it from adding a blank line.
    doc.paragraphs[-1].paragraph_format.line_spacing = Pt(1)
    set_columns(doc.sections[0], 1)
    set_columns(two_col, 2)
    add_body(doc, main_el)
    doc.save(DOCX_OUT)
    print(f"Word version written to {DOCX_OUT}")


if __name__ == "__main__":
    main()
