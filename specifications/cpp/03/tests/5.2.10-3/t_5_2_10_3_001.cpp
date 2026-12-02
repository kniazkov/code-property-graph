#include <cassert>

int main() {
    int value = 1;
    int* pointer = &value;
    int* same = reinterpret_cast<int*>(pointer);
    assert(same == pointer);
    return 0;
}
