#include <cassert>

int main() {
    int i = 42;
    int a[3] = {0, 0, 0};
    for (int i = 0; i < 3; i++)
        a[i] = i;
    assert(a[2] == 2);
    int j = i;
    assert(j == 42);
    return 0;
}
