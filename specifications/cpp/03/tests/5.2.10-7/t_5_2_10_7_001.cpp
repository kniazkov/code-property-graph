#include <cassert>

int main() {
    int value = 1;
    int* pointer = &value;
    unsigned char* bytes = reinterpret_cast<unsigned char*>(pointer);
    assert(bytes == reinterpret_cast<unsigned char*>(&value));
    return 0;
}
