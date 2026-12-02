#include <cassert>

int main() {
    const int value = 1;
    const int* pointer = &value;
    int* plain = const_cast<int*>(pointer);
    assert(plain == pointer);
    return 0;
}
