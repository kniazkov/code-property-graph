#include <cassert>

int main() {
    int value = 1;
    int* p = &value;
    assert(*p == 1);
    return 0;
}
