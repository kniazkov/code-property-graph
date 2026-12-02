#include <cassert>

int main() {
    int value = 1;
    const int* p = &value;
    assert(*p == 1);
    return 0;
}
