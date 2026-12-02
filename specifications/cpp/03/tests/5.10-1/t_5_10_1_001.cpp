#include <cassert>

int main() {
    int first = 1;
    int second = 1;
    int* left = &first;
    int* right = &second;
    assert(left != right);
    assert(left == &first);
    return 0;
}
