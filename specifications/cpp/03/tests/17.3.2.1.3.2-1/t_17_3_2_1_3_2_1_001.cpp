#include <cassert>
#include <cstring>

int main() {
    const char* s = "abc";
    assert(std::strlen(s) == 3);
    return 0;
}
