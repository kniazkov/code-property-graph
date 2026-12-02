struct Item {
    ~Item() {}
};

int main() {
    Item* pointer = new Item[2];
    delete[] pointer;
    return 0;
}
