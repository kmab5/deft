#pragma once

#include <cstdint>
#include <memory>
#include <stdexcept>
#include <string>
#include <utility>
#include <vector>

struct Bookmark {
    std::string title;
    int page;
    int depth;
};

struct Raster {
    void* pixels;
    int width, height, stride;
    float left, top, right, bottom;
};

struct Document {
    virtual ~Document() = default;
    virtual int count() const = 0;
    virtual std::pair<int,int> size(int page) = 0;
    virtual bool render(int page, const Raster& target) = 0;
    virtual std::string label(int page) = 0;
    virtual std::vector<Bookmark> outline() = 0;
    virtual std::string metadata(const std::string& key) = 0;
    virtual std::string xmp() { return {}; }
};

struct PasswordRequired : std::exception {};
struct ProtectedDocument : std::exception {};
std::unique_ptr<Document> openPdf(const std::string& file, const std::string& password);
std::unique_ptr<Document> openDjvu(const std::string& file);
