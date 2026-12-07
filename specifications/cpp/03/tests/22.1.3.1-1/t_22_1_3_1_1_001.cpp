#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    bool a = std::isalpha('a', loc);
    bool b = std::use_facet<std::ctype<char> >(loc).is(std::ctype_base::alpha, 'a');
    assert(a == b);
    return 0;
}
