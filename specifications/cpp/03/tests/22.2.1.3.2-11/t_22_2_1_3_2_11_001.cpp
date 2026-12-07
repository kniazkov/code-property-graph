#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    const std::ctype<char>& f = std::use_facet<std::ctype<char> >(loc);
    assert(f.narrow('a', '?') == 'a');
    return 0;
}
