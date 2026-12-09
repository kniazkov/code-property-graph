#include <sstream>

int main() {
    std::istringstream is;
    return (is.str() == "") ? 0 : 1;
}
