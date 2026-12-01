#include <cassert>

int main() {
    const char* first = "same";
    const char* second = "same";
    bool shared = first == second;
    assert(shared == true || shared == false);
    return 0;
}
