#include <cassert>

int main() {
    int a[3] = {1, 2, 3};
    assert(sizeof(a) == 3 * sizeof(int));
    return 0;
}
