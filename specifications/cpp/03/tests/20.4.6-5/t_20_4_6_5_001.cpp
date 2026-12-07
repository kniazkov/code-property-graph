#include <cassert>
#include <cstring>

int main() {
    char a[4];
    std::memset(a, 'x', 4);
    char b[4];
    std::memcpy(b, a, 4);
    assert(std::memcmp(a, b, 4) == 0);
    assert(std::memchr(a, 'x', 4) != 0);
    return 0;
}
