#include <cassert>

int main() {
    int a = 1, b = 2;
    int* p = &a;
    p = &b;
    assert(*p == 2);
    return 0;
}
