#include <cassert>
#include <cstring>

int main() {
    assert(std::strlen("abc") == 3);
    assert(std::strlen("") == 0);
    return 0;
}
