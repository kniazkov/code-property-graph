#include <cassert>

int main() {
    int x = 1;
    int* p = &x;
    assert(*p == 1);
    return 0;
}
