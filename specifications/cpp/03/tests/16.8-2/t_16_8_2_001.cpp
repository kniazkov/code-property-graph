#include <cassert>
#include <cstring>

int main() {
    const char* first = __DATE__;
    const char* second = __DATE__;
    assert(std::strcmp(first, second) == 0);
    return 0;
}
