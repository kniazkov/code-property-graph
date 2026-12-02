#include <cassert>

int main() {
    int value = 7;
    int* pointer = &value;
    void* erased = pointer;
    assert(erased == static_cast<void*>(pointer));
    return 0;
}
