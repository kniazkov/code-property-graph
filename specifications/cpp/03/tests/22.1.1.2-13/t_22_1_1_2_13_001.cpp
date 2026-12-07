#include <cassert>
#include <locale>

struct F : std::locale::facet {
    static std::locale::id id;
    F() : std::locale::facet(0) {}
};

std::locale::id F::id;

int main() {
    std::locale loc(std::locale::classic(), new F);
    assert(loc.name() == "*");
    return 0;
}
