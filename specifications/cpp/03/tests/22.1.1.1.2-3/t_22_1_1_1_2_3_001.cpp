#include <cassert>
#include <locale>

struct F : std::locale::facet {
    static std::locale::id id;
    F() : std::locale::facet(0) {}
};

std::locale::id F::id;

int main() {
    F f;
    (void)f;
    assert(true);
    return 0;
}
