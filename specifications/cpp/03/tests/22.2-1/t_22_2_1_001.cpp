#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    assert(std::use_facet<std::ctype<char> >(loc).is(std::ctype_base::digit, '1'));
    return 0;
}
