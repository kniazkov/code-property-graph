#include <cassert>

int main() {
    int x = 2;
    int* p = &x;
    assert(*p == 2);
    return 0;
}
