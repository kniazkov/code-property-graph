#include <sstream>

int main() {
    std::istringstream is;
    is.str("hello");
    return (is.str() == "hello") ? 0 : 1;
}
