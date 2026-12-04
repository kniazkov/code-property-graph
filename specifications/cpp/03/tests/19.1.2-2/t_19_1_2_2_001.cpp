#include <cassert>
#include <stdexcept>

int main() {
    std::domain_error e("message");
    assert(e.what() != 0);
    return 0;
}
