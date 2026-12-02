#include <cassert>

int main() {
    int value = 3;
    void* p = &value;
    int* q = static_cast<int*>(p);
    assert(*q == 3);
    return 0;
}
