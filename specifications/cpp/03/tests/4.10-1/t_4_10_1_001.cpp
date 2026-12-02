#include <cassert>

int main() {
    int* first = 0;
    int* second = 0;
    assert(first == second);
    assert(first == 0);
    return 0;
}
