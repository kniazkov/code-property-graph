#include <cassert>

int main() {
    int value = 1;
    void* erased = &value;
    int* restored = static_cast<int*>(erased);
    assert(restored == &value);
    return 0;
}
