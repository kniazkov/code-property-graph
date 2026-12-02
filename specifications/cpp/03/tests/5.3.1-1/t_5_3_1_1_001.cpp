#include <cassert>

int main() {
    int value = 3;
    int* pointer = &value;
    *pointer = 4;
    assert(value == 4);
    return 0;
}
