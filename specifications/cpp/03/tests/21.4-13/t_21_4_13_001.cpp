#include <cassert>
#include <cstring>

int main() {
    char buf[4];
    buf[0] = 'a';
    buf[1] = 'b';
    buf[2] = 'c';
    buf[3] = '\0';
    assert(std::memchr(buf, 'b', 3) == buf + 1);
    return 0;
}
