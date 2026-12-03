#include <cassert>

int main() {
    int x[] = { 1, 3, 5 };
    assert(sizeof(x) == 3 * sizeof(int));
    return 0;
}
