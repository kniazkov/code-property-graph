#include <cassert>
#include <locale>

int main() {
    std::locale loc(std::locale::classic(), new std::ctype<char>);
    assert(loc.name() == "*");
    return 0;
}
