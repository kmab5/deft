#include <algorithm>
#include <cstdlib>
#include <iostream>

#include "document.h"

int main(int argc, char** argv) {
    if (argc != 4) return 2;
    try {
        auto pdf = openPdf(argv[1], "");
        if (pdf->count() != 512 || pdf->label(0) != "i" ||
            pdf->metadata("Title") != "Deft native smoke" || pdf->outline().size() != 1 ||
            pdf->outline()[0].page != 511 || pdf->size(511).first != 96)
            throw std::runtime_error("PDF page tree, metadata, labels or contents failed");
        auto djvu = openDjvu(argv[2]);
        if (djvu->count() < 1 || djvu->size(0).first < 1)
            throw std::runtime_error("DjVu page size failed");
        for (auto* doc : {pdf.get(), djvu.get()}) {
            std::vector<uint32_t> raster(96 * 96);
            if (!doc->render(0, {raster.data(), 96, 96, 384, 0, 0, 1, 1}) ||
                std::all_of(raster.begin() + 1, raster.end(),
                            [&](uint32_t pixel) { return pixel == raster[0]; }))
                throw std::runtime_error("Page render produced no content");
        }
        auto blank = openDjvu(argv[3]);
        std::vector<uint32_t> paper(96 * 96);
        if (blank->count() != 1 || !blank->render(0, {paper.data(), 96, 96, 384, 0, 0, 1, 1}) ||
            !std::all_of(paper.begin(), paper.end(), [](uint32_t pixel) { return pixel == 0xffffffffu; }))
            throw std::runtime_error("INFO-only DjVu page failed to render white paper");
        std::cout << "Decoded PDF and DjVu pages, metadata, outline and page labels.\n";
    } catch (const std::exception& ex) {
        std::cerr << ex.what() << '\n';
        return 1;
    }
}
