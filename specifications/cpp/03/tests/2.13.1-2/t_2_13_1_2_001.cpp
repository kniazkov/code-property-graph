#include <cassert>

int main() {
    assert(sizeof(12) == sizeof(int));
    assert(sizeof(12u) == sizeof(unsigned int));
    assert(sizeof(12l) == sizeof(long));
    assert(sizeof(12ul) == sizeof(unsigned long));
    return 0;
}
