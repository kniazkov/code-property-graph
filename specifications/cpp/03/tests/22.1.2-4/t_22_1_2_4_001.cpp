#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    const std::ctype<char>& f = std::use_facet<std::ctype<char> >(loc);
    std::locale copy(loc);
    assert(f.is(std::ctype_base::alpha, 'a'));
    (void)copy;
    return 0;
}
