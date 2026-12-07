#include <cassert>
#include <locale>

int main() {
    std::ctype_base::mask m = std::ctype_base::alpha | std::ctype_base::digit;
    assert(m != 0);
    return 0;
}
