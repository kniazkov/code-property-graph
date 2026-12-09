#include <sstream>

int main() {
    std::istringstream is("ab");
    is.get();
    is.unget();
    return (is.peek() == 'a') ? 0 : 1;
}
