#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    const std::moneypunct<char>& mp = std::use_facet<std::moneypunct<char> >(loc);
    assert(mp.frac_digits() == 0);
    return 0;
}
