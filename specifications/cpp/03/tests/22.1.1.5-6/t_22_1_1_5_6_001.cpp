#include <cassert>
#include <locale>

int main() {
    assert(std::locale::classic() == std::locale::classic());
    return 0;
}
