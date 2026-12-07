#include <cassert>
#include <locale>

int main() {
    std::locale a("C");
    std::locale b("C");
    std::locale c = a.combine<std::ctype<char> >(b);
    assert(std::has_facet<std::ctype<char> >(c));
    return 0;
}
