#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    const std::ctype<char>& f = std::use_facet<std::ctype<char> >(loc);
    assert(f.is(std::ctype_base::alpha, 'a') == f.is(std::ctype_base::alpha, 'a'));
    return 0;
}
