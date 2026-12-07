#include <cassert>
#include <locale>

int main() {
    std::locale loc(std::locale::classic(), "C", std::locale::ctype);
    assert(std::has_facet<std::ctype<char> >(loc));
    return 0;
}
