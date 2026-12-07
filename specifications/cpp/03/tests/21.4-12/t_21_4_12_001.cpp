#include <cassert>
#include <cstring>

int main() {
    char buf[4];
    buf[0] = 'a';
    buf[1] = 'b';
    buf[2] = 'c';
    buf[3] = '\0';
    const void* cs = buf;
    const void* r1 = std::memchr(cs, 'b', 3);
    void* r2 = std::memchr(buf, 'b', 3);
    assert(r1 == buf + 1);
    assert(r2 == buf + 1);
    return 0;
}
