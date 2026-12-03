#include <zlib.h>

#include <string>

#include "core/fpdfapi/parser/cpdf_dictionary.h"
#include "core/fpdfapi/parser/cpdf_document.h"
#include "core/fpdfapi/parser/cpdf_stream.h"
#include "core/fpdfapi/parser/cpdf_stream_acc.h"
#include "fpdfsdk/cpdfsdk_helpers.h"
#include "public/fpdfview.h"

// PDFium's public metadata getter reads /Info, while XMP lives in the catalog.
std::string pdfXmp(FPDF_DOCUMENT handle) {
    auto doc = CPDFDocumentFromFPDFDocument(handle);
    if (!doc || !doc->GetRoot()) return {};
    auto stream = doc->GetRoot()->GetStreamFor("Metadata");
    constexpr size_t limit = 2 * 1024 * 1024;
    if (!stream || !stream->GetRawSize() || stream->GetRawSize() > limit) return {};
    auto data = pdfium::MakeRetain<CPDF_StreamAcc>(stream);
    data->LoadAllDataRaw();
    auto bytes = data->GetSpan();
    if (bytes.empty()) return {};
    if (!stream->HasFilter())
        return std::string(reinterpret_cast<const char*>(bytes.data()), bytes.size());
    std::string xml(limit, '\0');
    uLongf size = xml.size();
    if (uncompress(reinterpret_cast<Bytef*>(xml.data()), &size, bytes.data(), bytes.size()) != Z_OK)
        return {};
    xml.resize(size);
    return xml;
}
