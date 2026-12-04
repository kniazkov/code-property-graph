#include <cassert>
#include <exception>

struct E : std::exception {
    const char* what() const throw() { return "E"; }
};

int main() {
    E e;
    assert(e.what()[0] == 'E');
    return 0;
}
