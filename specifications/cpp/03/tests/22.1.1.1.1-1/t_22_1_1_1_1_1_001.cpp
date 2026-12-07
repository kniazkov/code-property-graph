#include <cassert>
#include <locale>

int main() {
    std::locale::category c = std::locale::collate | std::locale::ctype;
    assert(c != std::locale::none);
    assert((std::locale::all | std::locale::collate) == std::locale::all);
    return 0;
}
