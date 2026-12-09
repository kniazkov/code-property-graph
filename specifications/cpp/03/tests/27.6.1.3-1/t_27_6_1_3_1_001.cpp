#include <sstream>

int main() {
    std::istringstream is("abc");
    is.get();
    return (is.gcount() == 1) ? 0 : 1;
}
