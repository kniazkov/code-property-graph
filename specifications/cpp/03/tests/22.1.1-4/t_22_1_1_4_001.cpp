#include <cassert>
#include <locale>
#include <typeinfo>

struct MyFacet : std::locale::facet {
    static std::locale::id id;
    MyFacet() : std::locale::facet(0) {}
};

std::locale::id MyFacet::id;

int main() {
    std::locale loc;
    assert(!std::has_facet<MyFacet>(loc));
    bool threw = false;
    try {
        std::use_facet<MyFacet>(loc);
    } catch (std::bad_cast&) {
        threw = true;
    }
    assert(threw);
    return 0;
}
