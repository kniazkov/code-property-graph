#include <cassert>
#include <locale>

int main() {
    std::locale prev = std::locale::global(std::locale("C"));
    std::locale::global(prev);
    assert(true);
    return 0;
}
