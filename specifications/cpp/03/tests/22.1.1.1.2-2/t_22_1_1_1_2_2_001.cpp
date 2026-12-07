#include <cassert>
#include <locale>

struct F : std::locale::facet {
    static std::locale::id id;
    F() : std::locale::facet(1) {}
};

std::locale::id F::id;

int main() {
    std::locale loc(std::locale::classic(), new F);
    assert(std::has_facet<F>(loc));
    return 0;
}
