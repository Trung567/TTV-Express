import zipfile
import xml.etree.ElementTree as ET

docx_path = r"C:\Users\Trung\Downloads\He_thong_quan_ly_va_dat_ve_xe_khach_da_sua.docx"
out_path = r"C:\Users\Trung\AndroidStudioProjects\BusApp\docx_text.txt"

with zipfile.ZipFile(docx_path) as z:
    xml_content = z.read("word/document.xml")

root = ET.fromstring(xml_content)

paragraphs = []
for p in root.iter('{http://schemas.openxmlformats.org/wordprocessingml/2006/main}p'):
    texts = [node.text for node in p.iter('{http://schemas.openxmlformats.org/wordprocessingml/2006/main}t') if node.text]
    if texts:
        paragraphs.append("".join(texts))

with open(out_path, "w", encoding="utf-8") as f:
    f.write("\n".join(paragraphs))

print("DONE")
