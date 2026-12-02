#include <cassert>

int main() {
    int x = 1;
    int* p[2];
    p[0] = &x;
    p[1] = 0;
    assert(*p[0] == 1);
    return 0;
}
