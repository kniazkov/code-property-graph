#include <sstream>

int main() {
    std::istringstream is("abc");
    std::stringbuf* b = is.rdbuf();
    return (b != 0 && b->str() == "abc") ? 0 : 1;
}
