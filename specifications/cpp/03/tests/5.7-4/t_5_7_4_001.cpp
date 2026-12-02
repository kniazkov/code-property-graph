#include <cassert>

int main() {
    int value = 1;
    int* pointer = &value;
    assert(pointer + 0 == pointer);
    return 0;
}
