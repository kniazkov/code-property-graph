#include <cassert>
#include <locale>
#include <typeinfo>

struct F : std::locale::facet {
    static std::locale::id id;
    F() : std::locale::facet(0) {}
};

std::locale::id F::id;

int main() {
    std::locale loc;
    bool threw = false;
    try {
        std::use_facet<F>(loc);
    } catch (std::bad_cast&) {
        threw = true;
    }
    assert(threw);
    return 0;
}
