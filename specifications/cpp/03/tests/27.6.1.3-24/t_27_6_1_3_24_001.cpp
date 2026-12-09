#include <sstream>

int main() {
    std::istringstream is("abc");
    is.ignore(2);
    return (is.peek() == 'c') ? 0 : 1;
}
