#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    const std::ctype<char>& f = std::use_facet<std::ctype<char> >(loc);
    char buf[2];
    buf[0] = 'A';
    buf[1] = 'B';
    assert(f.tolower(buf, buf + 2) == buf + 2);
    return 0;
}
