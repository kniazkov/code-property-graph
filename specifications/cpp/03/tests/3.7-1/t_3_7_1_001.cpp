#include <cassert>

int global = 1;

int main() {
    int automatic = 2;
    int* dynamic = new int(3);
    int sum = global + automatic + *dynamic;
    delete dynamic;
    assert(sum == 6);
    return 0;
}
