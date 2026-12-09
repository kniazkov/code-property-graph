#include <streambuf>

struct B : std::streambuf {
protected:
    int sync() { return -1; }
};

int main() {
    B b;
    return (b.pubsync() == -1) ? 0 : 1;
}
