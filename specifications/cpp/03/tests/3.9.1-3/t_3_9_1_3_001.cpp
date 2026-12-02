#include <cassert>

int main() {
    assert(sizeof(unsigned int) == sizeof(int));
    assert(sizeof(unsigned long) == sizeof(long));
    return 0;
}
