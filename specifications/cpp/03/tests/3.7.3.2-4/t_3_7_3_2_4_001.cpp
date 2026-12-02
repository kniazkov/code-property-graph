#include <cassert>

int main() {
    int* p = new int(1);
    int value = *p;
    delete p;
    assert(value == 1);
    return 0;
}
