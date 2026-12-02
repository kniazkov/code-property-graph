#include <cassert>

int main() {
    int data[3];
    assert(sizeof(data) == 3 * sizeof(int));
    return 0;
}
