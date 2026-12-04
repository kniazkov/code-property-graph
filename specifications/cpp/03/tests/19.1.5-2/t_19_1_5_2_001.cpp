#include <cassert>
#include <stdexcept>

int main() {
    std::out_of_range e("message");
    assert(e.what() != 0);
    return 0;
}
