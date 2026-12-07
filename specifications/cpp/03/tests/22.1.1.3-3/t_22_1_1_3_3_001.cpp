#include <cassert>
#include <locale>
#include <stdexcept>

struct F : std::locale::facet {
    static std::locale::id id;
    F() : std::locale::facet(0) {}
};

std::locale::id F::id;

int main() {
    std::locale a;
    std::locale b;
    bool threw = false;
    try {
        a.combine<F>(b);
    } catch (std::runtime_error&) {
        threw = true;
    }
    assert(threw);
    return 0;
}
