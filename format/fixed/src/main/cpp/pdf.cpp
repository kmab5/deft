#include <algorithm>
#include <cmath>
#include <codecvt>
#include <locale>
#include <unordered_set>

#include "document.h"
#include "public/fpdf_catalog.h"
#include "public/fpdf_doc.h"
#include "public/fpdfview.h"

std::string pdfXmp(FPDF_DOCUMENT handle);

namespace {
template <typename F>
std::string wideString(F read) {
    const unsigned long bytes = read(nullptr, 0);
    if (bytes < 2 || bytes > 2 * 1024 * 1024 || bytes % 2) return {};
    std::u16string value(bytes / 2, u'\0');
    if (read(value.data(), bytes) != bytes) return {};
    while (!value.empty() && !value.back()) value.pop_back();
    try {
        return std::wstring_convert<std::codecvt_utf8_utf16<char16_t>, char16_t>().to_bytes(value);
    } catch (const std::range_error&) {
        return {};
    }
}

class Pdf final : public Document {
    FPDF_DOCUMENT doc;

   public:
    explicit Pdf(FPDF_DOCUMENT document) : doc(document) {}
    ~Pdf() override { FPDF_CloseDocument(doc); }
    int count() const override { return FPDF_GetPageCount(doc); }
    std::pair<int, int> size(int page) override {
        FS_SIZEF dimensions{};
        if (!FPDF_GetPageSizeByIndexF(doc, page, &dimensions) ||
            !(dimensions.width > 0 && dimensions.width <= 1000000 && dimensions.height > 0 &&
              dimensions.height <= 1000000))
            throw std::runtime_error("Cannot read PDF page dimensions");
        return {std::max(1L, std::lround(dimensions.width)),
                std::max(1L, std::lround(dimensions.height))};
    }
    bool render(int index, const Raster& t) override {
        auto page = FPDF_LoadPage(doc, index);
        if (!page) return false;
        auto bitmap = FPDFBitmap_CreateEx(t.width, t.height, FPDFBitmap_BGRA, t.pixels, t.stride);
        if (bitmap) {
            FPDFBitmap_FillRect(bitmap, 0, 0, t.width, t.height, 0xffffffff);
            double w = t.width / double(t.right - t.left), h = t.height / double(t.bottom - t.top);
            if (w <= INT32_MAX && h <= INT32_MAX)
                FPDF_RenderPageBitmap(bitmap, page, -std::lround(t.left * w),
                                      -std::lround(t.top * h), std::lround(w), std::lround(h), 0,
                                      FPDF_ANNOT | FPDF_REVERSE_BYTE_ORDER);
            else {
                FPDFBitmap_Destroy(bitmap);
                FPDF_ClosePage(page);
                return false;
            }
            FPDFBitmap_Destroy(bitmap);
        }
        FPDF_ClosePage(page);
        return bitmap != nullptr;
    }
    std::string label(int page) override {
        return wideString([&](void* buffer, unsigned long bytes) {
            return FPDF_GetPageLabel(doc, page, buffer, bytes);
        });
    }
    std::string metadata(const std::string& key) override {
        if (key == "XMP") return pdfXmp(doc);
        return wideString([&](void* buffer, unsigned long bytes) {
            return FPDF_GetMetaText(doc, key.c_str(), buffer, bytes);
        });
    }
    std::vector<Bookmark> outline() override {
        std::vector<Bookmark> result;
        std::vector<std::pair<FPDF_BOOKMARK, int>> pending{
            {FPDFBookmark_GetFirstChild(doc, nullptr), 0}};
        std::unordered_set<FPDF_BOOKMARK> seen;
        while (!pending.empty() && seen.size() < 20000) {
            auto [bookmark, depth] = pending.back();
            pending.pop_back();
            if (!bookmark || !seen.insert(bookmark).second) continue;
            auto dest = FPDFBookmark_GetDest(doc, bookmark);
            if (!dest) {
                auto action = FPDFBookmark_GetAction(bookmark);
                if (action && FPDFAction_GetType(action) == PDFACTION_GOTO)
                    dest = FPDFAction_GetDest(doc, action);
            }
            int page = dest ? FPDFDest_GetDestPageIndex(doc, dest) : -1;
            auto title = wideString([&](void* buf, unsigned long n) {
                return FPDFBookmark_GetTitle(bookmark, buf, n);
            });
            if (page >= 0 && page < count() && !title.empty())
                result.push_back({title, page, depth});
            pending.emplace_back(FPDFBookmark_GetNextSibling(doc, bookmark), depth);
            if (depth < 64)
                pending.emplace_back(FPDFBookmark_GetFirstChild(doc, bookmark), depth + 1);
        }
        return result;
    }
};
}  // namespace

std::unique_ptr<Document> openPdf(const std::string& file, const std::string& password) {
    static const bool ready = [] {
        FPDF_InitLibrary();
        return true;
    }();
    (void)ready;
    auto handle = FPDF_LoadDocument(file.c_str(), password.c_str());
    if (!handle) {
        if (FPDF_GetLastError() == FPDF_ERR_PASSWORD) throw PasswordRequired{};
        if (FPDF_GetLastError() == FPDF_ERR_SECURITY) throw ProtectedDocument{};
        throw std::runtime_error("Could not open PDF");
    }
    return std::make_unique<Pdf>(handle);
}
