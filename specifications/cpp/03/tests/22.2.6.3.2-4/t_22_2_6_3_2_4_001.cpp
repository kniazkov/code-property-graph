#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    const std::moneypunct<char>& mp = std::use_facet<std::moneypunct<char> >(loc);
    assert(mp.curr_symbol().empty());
    return 0;
}
