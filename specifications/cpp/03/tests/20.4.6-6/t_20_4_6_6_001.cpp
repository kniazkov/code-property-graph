#include <cassert>
#include <cstring>

int main() {
    const char* s = "abc";
    assert(std::memchr(s, 'b', 3) == s + 1);
    return 0;
}
