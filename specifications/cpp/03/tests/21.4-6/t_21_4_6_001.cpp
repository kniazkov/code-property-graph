#include <cassert>
#include <cstring>

int main() {
    char buf[4];
    buf[0] = 'a';
    buf[1] = 'b';
    buf[2] = 'c';
    buf[3] = '\0';
    const char* cs = buf;
    const char* r1 = std::strpbrk(cs, "bc");
    char* r2 = std::strpbrk(buf, "bc");
    assert(r1 == buf + 1);
    assert(r2 == buf + 1);
    return 0;
}
