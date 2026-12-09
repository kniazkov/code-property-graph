#include <sstream>

int main() {
    std::istringstream is("abc");
    return (is.gcount() == 0) ? 0 : 1;
}
