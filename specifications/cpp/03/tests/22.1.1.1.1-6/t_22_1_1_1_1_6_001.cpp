#include <cassert>
#include <locale>

int main() {
    std::ctype<char>* c = 0;
    std::moneypunct<char, true>* m = 0;
    (void)c;
    (void)m;
    assert(true);
    return 0;
}
