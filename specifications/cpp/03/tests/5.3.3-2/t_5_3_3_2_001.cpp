#include <cassert>

int main() {
    int data[3];
    assert(sizeof(data) == 3 * sizeof(int));
    int& reference = data[0];
    assert(sizeof(reference) == sizeof(int));
    return 0;
}
