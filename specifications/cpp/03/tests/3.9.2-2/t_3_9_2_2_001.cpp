#include <cassert>

int main() {
    int value = 1;
    int* p = &value;
    int** pp = &p;
    assert(**pp == 1);
    return 0;
}
