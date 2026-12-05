#include <algorithm>
#include <cctype>
#include <cmath>
#include <cstdlib>
#include <cstring>
#include <map>
#include <optional>
#include <sstream>

#include "ddjvuapi.h"
#include "document.h"
#include "miniexp.h"

namespace {
class Djvu final : public Document {
    ddjvu_context_t* context = nullptr;
    ddjvu_document_t* doc = nullptr;
    std::map<int, std::string> labels;
    std::optional<std::map<std::string, std::string>> metadataFields;
    // A successfully decoded INFO-only page has dimensions but no raster layers.
    // Check the decoder's IFF chunk inventory before treating an empty render as paper.
    bool infoOnly(int index) const {
        std::unique_ptr<char, decltype(&std::free)> dump(ddjvu_document_get_pagedump(doc, index), &std::free);
        if (!dump) return false;
        std::istringstream lines(dump.get());
        std::string line, chunk;
        bool info = false;
        while (std::getline(lines, line)) {
            std::istringstream row(line);
            if (!(row >> chunk)) continue;
            if (chunk == "INFO") info = true;
            else if (chunk != "FORM:DJVU") return false;
        }
        return info;
    }
    static std::string lower(std::string text) {
        std::transform(text.begin(), text.end(), text.begin(),
                       [](unsigned char c) { return char(std::tolower(c)); });
        return text;
    }
    void readFields(miniexp_t annotation) {
        auto keys = ddjvu_anno_get_metadata_keys(annotation);
        if (keys) {
            for (int i = 0; keys[i]; ++i) {
                auto value = ddjvu_anno_get_metadata(annotation, keys[i]);
                if (value && *value)
                    metadataFields->try_emplace(lower(miniexp_to_name(keys[i])), value);
            }
            std::free(keys);
        }
        ddjvu_miniexp_release(doc, annotation);
    }
    void pump() {
        ddjvu_message_wait(context);
        while (ddjvu_message_peek(context)) ddjvu_message_pop(context);
    }
    template <typename F>
    miniexp_t awaitExpr(F read) {
        miniexp_t value;
        while ((value = read()) == miniexp_dummy) pump();
        return value;
    }
    int destination(const char* url) {
        if (!url || *url != '#' || !url[1]) return -1;
        char* end;
        long number = std::strtol(url + 1, &end, 10);
        if (!*end && number > 0 && number <= count()) return int(number - 1);
        return ddjvu_document_search_pageno(doc, url + 1);
    }
    void visit(miniexp_t nodes, int depth, std::vector<Bookmark>& result, int& budget) {
        while (miniexp_consp(nodes) && depth <= 64 && budget-- > 0) {
            auto item = miniexp_car(nodes);
            auto title = miniexp_to_str(miniexp_nth(0, item));
            auto page = destination(miniexp_to_str(miniexp_nth(1, item)));
            if (title && page >= 0 && page < count()) result.push_back({title, page, depth});
            visit(miniexp_cdr(miniexp_cdr(item)), depth + 1, result, budget);
            nodes = miniexp_cdr(nodes);
        }
    }

   public:
    void open(const std::string& file) {
        context = ddjvu_context_create("Deft");
        if (!context) throw std::runtime_error("Could not start DjVu decoder");
        ddjvu_cache_set_size(context, 24 * 1024 * 1024);
        doc = ddjvu_document_create_by_filename_utf8(context, file.c_str(), 0);
        if (!doc) throw std::runtime_error("Could not open DjVu");
        while (!ddjvu_document_decoding_done(doc)) pump();
        if (ddjvu_document_decoding_error(doc))
            throw std::runtime_error("Could not read DjVu document");
        auto type = ddjvu_document_get_type(doc);
        if (type == DDJVU_DOCTYPE_INDIRECT || type == DDJVU_DOCTYPE_OLD_INDEXED)
            throw std::runtime_error("This DjVu needs external component files");
        for (int i = 0; i < ddjvu_document_get_filenum(doc); ++i) {
            ddjvu_fileinfo_t info{};
            ddjvu_status_t state;
            while ((state = ddjvu_document_get_fileinfo(doc, i, &info)) < DDJVU_JOB_OK) pump();
            if (state == DDJVU_JOB_OK && info.type == 'P' && info.title && *info.title &&
                (!info.id || std::strcmp(info.title, info.id)))
                labels.emplace(info.pageno, info.title);
        }
    }
    ~Djvu() override {
        if (doc) ddjvu_document_release(doc);
        if (context) ddjvu_context_release(context);
    }
    int count() const override { return ddjvu_document_get_pagenum(doc); }
    std::pair<int, int> size(int page) override {
        ddjvu_pageinfo_t info{};
        ddjvu_status_t state;
        while ((state = ddjvu_document_get_pageinfo(doc, page, &info)) < DDJVU_JOB_OK) pump();
        if (state != DDJVU_JOB_OK || info.width <= 0 || info.height <= 0)
            throw std::runtime_error("Cannot read DjVu page dimensions");
        return {info.width, info.height};
    }
    bool render(int index, const Raster& t) override {
        double w = t.width / double(t.right - t.left), h = t.height / double(t.bottom - t.top);
        if (w > INT32_MAX || h > INT32_MAX) return false;
        auto page = ddjvu_page_create_by_pageno(doc, index);
        if (!page) return false;
        while (!ddjvu_page_decoding_done(page)) pump();
        bool ok = false;
        if (!ddjvu_page_decoding_error(page)) {
            unsigned masks[] = {0x000000ff, 0x0000ff00, 0x00ff0000, 0xff000000};
            auto fmt = ddjvu_format_create(DDJVU_FORMAT_RGBMASK32, 4, masks);
            if (fmt) {
                ddjvu_format_set_row_order(fmt, 1);
                ddjvu_format_set_y_direction(fmt, 1);
                ddjvu_rect_t entire{0, 0, (unsigned)std::lround(w), (unsigned)std::lround(h)};
                ddjvu_rect_t area{(int)std::lround(t.left * w), (int)std::lround(t.top * h),
                                  (unsigned)t.width, (unsigned)t.height};
                ok = ddjvu_page_render(page, DDJVU_RENDER_COLOR, &entire, &area, fmt, t.stride,
                                       (char*)t.pixels);
                ddjvu_format_release(fmt);
                if (!ok && infoOnly(index)) {
                    auto pixels = static_cast<unsigned char*>(t.pixels);
                    for (int y = 0; y < t.height; ++y)
                        std::memset(pixels + size_t(y) * t.stride, 0xff, size_t(t.width) * 4);
                    ok = true;
                }
            }
        }
        ddjvu_page_release(page);
        return ok;
    }
    std::string label(int page) override {
        auto it = labels.find(page);
        return it == labels.end() ? "" : it->second;
    }
    std::vector<Bookmark> outline() override {
        auto root = awaitExpr([&] { return ddjvu_document_get_outline(doc); });
        std::vector<Bookmark> entries;
        int budget = 20000;
        visit(miniexp_cdr(root), 0, entries, budget);
        ddjvu_miniexp_release(doc, root);
        return entries;
    }
    std::string metadata(const std::string& key) override {
        if (!metadataFields) {
            metadataFields.emplace();
            readFields(awaitExpr([&] { return ddjvu_document_get_anno(doc, 1); }));
            if (count()) readFields(awaitExpr([&] { return ddjvu_document_get_pageanno(doc, 0); }));
        }
        auto it = metadataFields->find(lower(key));
        return it == metadataFields->end() ? "" : it->second;
    }
};
}  // namespace

std::unique_ptr<Document> openDjvu(const std::string& file) {
    auto document = std::make_unique<Djvu>();
    document->open(file);
    return document;
}
