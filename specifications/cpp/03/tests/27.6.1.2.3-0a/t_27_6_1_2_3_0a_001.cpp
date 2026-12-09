#include <sstream>

static std::istream& f(std::istream& is) {
    is.get();
    return is;
}

int main() {
    std::istringstream is("ab");
    is >> f;
    return (is.peek() == 'b') ? 0 : 1;
}
