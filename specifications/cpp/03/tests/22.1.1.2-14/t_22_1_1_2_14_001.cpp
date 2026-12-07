#include <cassert>
#include <locale>

int main() {
    std::locale a("C");
    std::locale b("C");
    std::locale loc(a, b, std::locale::ctype);
    assert(std::has_facet<std::ctype<char> >(loc));
    return 0;
}
