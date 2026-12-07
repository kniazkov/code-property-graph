#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    assert(std::has_facet<std::ctype<char> >(loc));
    assert(std::has_facet<std::ctype<wchar_t> >(loc));
    return 0;
}
