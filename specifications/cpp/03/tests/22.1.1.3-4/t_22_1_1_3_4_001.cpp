#include <cassert>
#include <locale>

int main() {
    std::locale a("C");
    std::locale b("C");
    std::locale c = a.combine<std::ctype<char> >(b);
    assert(c.name() == "*");
    return 0;
}
