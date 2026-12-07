#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    const std::moneypunct<char>& mp = std::use_facet<std::moneypunct<char> >(loc);
    std::money_base::pattern p = mp.pos_format();
    assert(p.field[0] == std::money_base::symbol);
    assert(p.field[1] == std::money_base::sign);
    assert(p.field[2] == std::money_base::none);
    assert(p.field[3] == std::money_base::value);
    return 0;
}
