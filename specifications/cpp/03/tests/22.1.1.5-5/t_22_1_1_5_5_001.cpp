#include <cassert>
#include <locale>

int main() {
    assert(std::locale::classic() == std::locale("C"));
    return 0;
}
