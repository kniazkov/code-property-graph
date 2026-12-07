#include <cassert>
#include <locale>

int main() {
    std::locale old = std::locale::global(std::locale("C"));
    std::locale current;
    assert(current == std::locale("C"));
    std::locale::global(old);
    return 0;
}
