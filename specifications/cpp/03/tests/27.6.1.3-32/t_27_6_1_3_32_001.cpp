#include <sstream>

int main() {
    std::istringstream is("ab");
    is.get();
    is.putback('a');
    return (is.peek() == 'a') ? 0 : 1;
}
